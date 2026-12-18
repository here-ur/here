package ur.here.common.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Set;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import ur.here.common.config.AiProperties;
import ur.here.common.domain.StructuredRequest;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.service.port.AiClient;

/**
 * Runyour 호출(Next의 memory.ts·context-model.ts와 같은 요청·검사).
 * 429·5xx는 최대 3번까지 0.25초, 0.5초 뒤 다시 보낸다. 서버가 5초 넘게 기다리라고 하면 다시 보내지 않고 실패한다.
 */
@Component
@EnableConfigurationProperties(AiProperties.class)
class RunyourAiClient implements AiClient {

    private static final String EMBEDDING_MODEL = "text-embedding-3-large";
    /** Runyour가 모델을 찾는 이름. 이미 저장된 벡터와 맞도록 모델은 바꾸지 않는다 */
    private static final String EMBEDDING_REQUEST_MODEL = "openai/" + EMBEDDING_MODEL;
    private static final int MAX_EMBEDDING_INPUT_CHARS = 1600;
    private static final int MAX_RESPONSE_BYTES = 128 * 1024;
    private static final int MAX_ATTEMPTS = 3;
    private static final Duration FIRST_RETRY_WAIT = Duration.ofMillis(250);
    private static final Duration LONGEST_RETRY_AFTER = Duration.ofSeconds(5);
    private static final Set<Integer> RETRY_STATUSES = Set.of(429, 500, 502, 503, 504);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final AiProperties properties;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    // 리디렉트는 따라가지 않는다(키가 다른 곳으로 가지 않게). HttpClient 기본값이 NEVER
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    RunyourAiClient(AiProperties properties, JsonMapper jsonMapper, Clock clock) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** JSON 스키마에 맞는 답을 받는다(Responses API, 저장하지 않음) */
    @Override
    public JsonNode structuredResponse(StructuredRequest request, Duration timeout) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("model", properties.getSummaryModel());
        body.put("store", false);
        body.put("stream", false);
        body.putObject("reasoning").put("effort", request.getEffort().apiValue());
        body.put("max_output_tokens", request.getMaxOutputTokens());
        body.put("instructions", request.getInstructions());
        ObjectNode userInput = body.putArray("input").addObject();
        userInput.put("role", "user");
        userInput.put("content", request.getInput());
        ObjectNode format = body.putObject("text").putObject("format");
        format.put("type", "json_schema");
        format.put("name", request.getName());
        format.put("strict", true);
        JsonNode schema = jsonMapper.valueToTree(request.getSchema());
        format.set("schema", schema);

        JsonNode response = post("/responses", body, timeout);
        String text = outputText(response);
        return parse(text);
    }

    /** 텍스트를 1536차원 숫자 배열로 바꾼다 */
    @Override
    public float[] embedding(String text, Duration timeout) {
        if (text.isBlank() || text.length() > MAX_EMBEDDING_INPUT_CHARS) {
            throw new IllegalArgumentException("invalid embedding input");
        }
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("model", EMBEDDING_REQUEST_MODEL);
        body.put("dimensions", EMBEDDING_DIMENSIONS);
        body.put("encoding_format", "float");
        body.put("input", text);

        JsonNode response = post("/embeddings", body, timeout);
        return vectorOf(response);
    }

    /** 요약·분석 모델 이름 */
    @Override
    public String summaryModel() {
        return properties.getSummaryModel();
    }

    /** 응답에서 답 글자만 모은다(생각 과정 등 다른 항목은 건너뜀) */
    private String outputText(JsonNode response) {
        String status = response.path("status").asString("");
        JsonNode output = response.path("output");
        if (!"completed".equals(status) || !output.isArray()) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode item : output) {
            if (!"message".equals(item.path("type").asString(""))) {
                continue;
            }
            for (JsonNode part : item.path("content")) {
                if ("output_text".equals(part.path("type").asString(""))) {
                    text.append(part.path("text").asString(""));
                }
            }
        }
        return text.toString();
    }

    /** 임베딩 응답 검사: 모델, 한 건, 1536개 숫자, 모두 0은 아님 */
    private float[] vectorOf(JsonNode response) {
        String model = response.path("model").asString("");
        JsonNode data = response.path("data");
        boolean expectedModel = EMBEDDING_MODEL.equals(model) || EMBEDDING_REQUEST_MODEL.equals(model);
        if (!expectedModel || !data.isArray() || data.size() != 1) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        JsonNode values = data.get(0).path("embedding");
        if (!values.isArray() || values.size() != EMBEDDING_DIMENSIONS) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        float[] vector = new float[EMBEDDING_DIMENSIONS];
        boolean anyNonZero = false;
        for (int i = 0; i < EMBEDDING_DIMENSIONS; i++) {
            JsonNode value = values.get(i);
            boolean finiteNumber = value.isNumber() && Double.isFinite(value.asDouble());
            if (!finiteNumber) {
                throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
            }
            vector[i] = (float) value.asDouble();
            anyNonZero = anyNonZero || vector[i] != 0;
        }
        if (!anyNonZero) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        return vector;
    }

    /** 보내고, 429·5xx면 정해진 만큼 다시 보낸다 */
    private JsonNode post(String path, ObjectNode body, Duration timeout) {
        if (properties.getApiKey().isEmpty()) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        URI uri = endpoint(path);
        String json = jsonMapper.writeValueAsString(body);
        Instant deadline = clock.instant().plus(timeout);
        for (int attempt = 1; ; attempt++) {
            Duration remaining = Duration.between(clock.instant(), deadline);
            if (remaining.isNegative() || remaining.isZero()) {
                throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
            }
            HttpResponse<InputStream> response = send(uri, json, remaining);
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                byte[] bytes = readLimited(response);
                return parse(bytes);
            }
            closeQuietly(response);
            boolean retryable = RETRY_STATUSES.contains(status) && attempt < MAX_ATTEMPTS;
            Duration retryAfter = retryAfter(response);
            boolean longCooldown = retryAfter != null && retryAfter.compareTo(LONGEST_RETRY_AFTER) > 0;
            if (!retryable || longCooldown) {
                // 상태 코드만 남긴다(429면 크레딧 소진 등). 보낸 내용·받은 내용은 남기지 않음
                throw new BusinessException(ErrorCode.AI_UNAVAILABLE, new IllegalStateException("status " + status));
            }
            // 0.25초, 0.5초. 서버가 더 길게(5초 이내) 기다리라고 하면 그만큼
            Duration wait = FIRST_RETRY_WAIT.multipliedBy(1L << (attempt - 1));
            if (retryAfter != null && retryAfter.compareTo(wait) > 0) {
                wait = retryAfter;
            }
            sleep(wait);
        }
    }

    private HttpResponse<InputStream> send(URI uri, String json, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Authorization", "Bearer " + properties.getApiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE, e);
        }
    }

    /** 주소 확인: https만(테스트용 내 컴퓨터 주소만 http 허용), 계정 정보·쿼리 없이 */
    private URI endpoint(String path) {
        URI base = URI.create(properties.getBaseUrl());
        boolean loopback = "127.0.0.1".equals(base.getHost()) || "localhost".equals(base.getHost());
        boolean secure = "https".equals(base.getScheme()) || ("http".equals(base.getScheme()) && loopback);
        boolean clean = base.getUserInfo() == null && base.getQuery() == null && base.getFragment() == null;
        if (!secure || !clean) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        String basePath = base.getPath().replaceAll("/+$", "");
        return base.resolve(basePath + path);
    }

    /** 응답은 128KB까지만 읽는다 */
    private byte[] readLimited(HttpResponse<InputStream> response) {
        try (InputStream body = response.body()) {
            byte[] bytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
            if (bytes.length > MAX_RESPONSE_BYTES) {
                throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
            }
            return bytes;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE, e);
        }
    }

    /** Retry-After: 초 또는 날짜. 없으면 null */
    private Duration retryAfter(HttpResponse<InputStream> response) {
        String value = response.headers().firstValue("Retry-After").orElse(null);
        if (value == null) {
            return null;
        }
        if (value.matches("\\d+")) {
            return Duration.ofSeconds(Long.parseLong(value));
        }
        try {
            Instant at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return Duration.between(clock.instant(), at);
        } catch (DateTimeParseException e) {
            // 읽을 수 없는 값은 오래 기다리라는 뜻으로 보고 다시 보내지 않는다
            return Duration.ofDays(1);
        }
    }

    private JsonNode parse(byte[] bytes) {
        try {
            return jsonMapper.readTree(bytes);
        } catch (JacksonException e) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE, e);
        }
    }

    private JsonNode parse(String text) {
        try {
            return jsonMapper.readTree(text);
        } catch (JacksonException e) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE, e);
        }
    }

    private static void closeQuietly(HttpResponse<InputStream> response) {
        try (InputStream ignored = response.body()) {
            // 다시 보내기 전에 앞 응답의 연결을 놓아준다
        } catch (IOException e) {
            // 이미 닫힌 연결
        }
    }

    private static void sleep(Duration wait) {
        try {
            Thread.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE, e);
        }
    }
}
