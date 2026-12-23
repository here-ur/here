package ur.here.common.ai;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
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
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.http.TimedBodyReader;

/**
 * Runyour 호출(Next의 memory.ts·context-model.ts와 같은 요청·검사).
 * 429·5xx는 0.25초, 0.5초 간격으로 재시도한다(최대 3번 호출). Retry-After가 5초를 넘으면 재시도하지 않고 실패한다.
 */
@Component
@EnableConfigurationProperties(AiProperties.class)
class RunyourAiClient implements AiClient {

    private static final String EMBEDDING_MODEL = "text-embedding-3-large";
    /** Runyour가 모델을 찾는 이름. 이미 저장된 벡터와 맞도록 모델은 바꾸지 않는다 */
    private static final String EMBEDDING_REQUEST_MODEL = "openai/" + EMBEDDING_MODEL;
    private static final int MAX_EMBEDDING_INPUT_CHARS = 1600;
    private static final int MAX_RESPONSE_BYTES = 128 * 1024;
    /** 대화 답에는 암호화된 생각 과정이 함께 와서 크다 */
    private static final int MAX_REPLY_RESPONSE_BYTES = 1024 * 1024;
    private static final int REPLY_MAX_OUTPUT_TOKENS = 4096;
    private static final int MAX_ATTEMPTS = 3;
    private static final int SINGLE_ATTEMPT = 1;
    /** 웹 검색을 지원하는 모델 */
    private static final String SEARCH_MODEL = "openai/gpt-5.6-sol";
    private static final int SEARCH_MAX_OUTPUT_TOKENS = 1600;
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
        String model = request.isChatModelUsed() ? properties.getChatModel() : properties.getSummaryModel();
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("model", model);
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

        int maxAttempts = request.isRetryable() ? MAX_ATTEMPTS : SINGLE_ATTEMPT;
        JsonNode response = post("/responses", body, timeout, maxAttempts);
        String text = outputText(response);
        return parse(text);
    }

    /** 회원이 기다리는 답이라 재시도하지 않는다. 저장하지 않는 대신 생각 과정을 암호화된 채로 받아 다음 요청에 돌려보낸다 */
    @Override
    public JsonNode reply(AiReplyRequest request, Duration timeout) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("model", properties.getChatModel());
        body.put("instructions", request.getInstructions());
        body.set("input", request.getInput());
        body.put("stream", false);
        body.put("store", false);
        body.putObject("reasoning").put("effort", request.getEffort().apiValue());
        body.putArray("include").add("reasoning.encrypted_content");
        body.put("max_output_tokens", REPLY_MAX_OUTPUT_TOKENS);
        JsonNode tools = jsonMapper.valueToTree(request.getTools());
        body.set("tools", tools);
        body.put("tool_choice", request.isToolAllowed() ? "auto" : "none");
        return post("/responses", body, timeout, SINGLE_ATTEMPT, MAX_REPLY_RESPONSE_BYTES);
    }

    /** 검색을 꼭 한 번 하게 한다. 동기 응답이라 재시도하지 않는다 */
    @Override
    public JsonNode webSearch(String instructions, String query, Duration timeout) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("model", SEARCH_MODEL);
        body.put("store", false);
        body.put("instructions", instructions);
        body.put("input", query);
        ObjectNode tool = body.putArray("tools").addObject();
        tool.put("type", "web_search");
        tool.put("search_context_size", "low");
        body.put("tool_choice", "required");
        body.put("max_tool_calls", 1);
        body.putObject("reasoning").put("effort", ReasoningEffort.LOW.apiValue());
        body.put("max_output_tokens", SEARCH_MAX_OUTPUT_TOKENS);
        return post("/responses", body, timeout, SINGLE_ATTEMPT);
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

        JsonNode response = post("/embeddings", body, timeout, MAX_ATTEMPTS);
        return vectorOf(response);
    }

    /** 키가 있는지 */
    @Override
    public boolean isConfigured() {
        return !properties.getApiKey().isEmpty();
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

    /** 보내고, 429·5xx면 maxAttempts번까지 다시 보낸다 */
    private JsonNode post(String path, ObjectNode body, Duration timeout, int maxAttempts) {
        return post(path, body, timeout, maxAttempts, MAX_RESPONSE_BYTES);
    }

    private JsonNode post(String path, ObjectNode body, Duration timeout, int maxAttempts, int maxResponseBytes) {
        if (properties.getApiKey().isEmpty()) {
            throw new BusinessException(ErrorCode.AI_KEY_MISSING);
        }
        URI uri = endpoint(path);
        String json = jsonMapper.writeValueAsString(body);
        Instant deadline = clock.instant().plus(timeout);
        for (int attempt = 1; ; attempt++) {
            Duration remaining = Duration.between(clock.instant(), deadline);
            if (remaining.isNegative() || remaining.isZero()) {
                throw new BusinessException(ErrorCode.AI_TIMEOUT);
            }
            HttpResponse<InputStream> response = send(uri, json, remaining);
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                Duration bodyTimeout = Duration.between(clock.instant(), deadline);
                byte[] bytes = readLimited(response, maxResponseBytes, bodyTimeout);
                return parse(bytes);
            }
            closeQuietly(response);
            boolean retryable = RETRY_STATUSES.contains(status) && attempt < maxAttempts;
            Duration retryAfter = retryAfter(response);
            boolean longCooldown = retryAfter != null && retryAfter.compareTo(LONGEST_RETRY_AFTER) > 0;
            if (!retryable || longCooldown) {
                // 상태 코드만 남긴다(429면 크레딧 소진 등). 보낸 내용·받은 내용은 남기지 않음
                ErrorCode errorCode = errorCodeOf(status);
                throw new BusinessException(errorCode, new IllegalStateException("status " + status));
            }
            // 0.25초, 0.5초. Retry-After가 더 길면(5초 이내) 그 값을 쓴다
            Duration wait = FIRST_RETRY_WAIT.multipliedBy(1L << (attempt - 1));
            if (retryAfter != null && retryAfter.compareTo(wait) > 0) {
                wait = retryAfter;
            }
            sleep(wait);
        }
    }

    /** 제공사가 거절한 이유를 앱에 줄 실패로 바꾼다 */
    private static ErrorCode errorCodeOf(int status) {
        return switch (status) {
            case 401, 403 -> ErrorCode.AI_KEY_REJECTED;
            case 429 -> ErrorCode.AI_BUSY;
            case 408, 504 -> ErrorCode.AI_TIMEOUT;
            default -> status >= 500 ? ErrorCode.AI_UNAVAILABLE : ErrorCode.AI_REQUEST_REJECTED;
        };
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
        } catch (HttpTimeoutException e) {
            throw new BusinessException(ErrorCode.AI_TIMEOUT, e);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.AI_CONNECTION_FAILED, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE, e);
        }
    }

    /** 주소 확인: https만(테스트용 내 컴퓨터 주소만 http 허용), 계정 정보·쿼리 없이 */
    private URI endpoint(String path) {
        URI base = baseUri();
        boolean loopback = "127.0.0.1".equals(base.getHost()) || "localhost".equals(base.getHost());
        boolean secure = "https".equals(base.getScheme()) || ("http".equals(base.getScheme()) && loopback);
        boolean clean = base.getUserInfo() == null && base.getQuery() == null && base.getFragment() == null;
        if (!secure || !clean) {
            throw new BusinessException(ErrorCode.AI_ADDRESS_INVALID);
        }
        String basePath = base.getPath().replaceAll("/+$", "");
        return base.resolve(basePath + path);
    }

    private URI baseUri() {
        try {
            return URI.create(properties.getBaseUrl());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.AI_ADDRESS_INVALID, e);
        }
    }

    /** 응답은 maxBytes까지만, timeout 안에서만 읽는다 */
    private byte[] readLimited(HttpResponse<InputStream> response, int maxBytes, Duration timeout) {
        byte[] bytes;
        try {
            bytes = TimedBodyReader.read(response.body(), maxBytes + 1, timeout);
        } catch (HttpTimeoutException e) {
            throw new BusinessException(ErrorCode.AI_TIMEOUT, e);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.AI_CONNECTION_FAILED, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE, e);
        }
        if (bytes.length > maxBytes) {
            throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
        }
        return bytes;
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
            // Retry-After를 파싱할 수 없으면 재시도하지 않게 긴 값을 돌려준다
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
            // 재시도 전에 이전 응답의 커넥션을 반환한다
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
