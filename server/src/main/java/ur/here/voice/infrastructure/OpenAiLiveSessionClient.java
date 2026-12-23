package ur.here.voice.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.http.TimedBodyReader;
import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.LiveSessionResult;
import ur.here.voice.domain.enums.LiveRefusalReason;
import ur.here.voice.service.port.LiveSessionClient;
import ur.here.voice.service.port.LiveSessionRefusedException;

/**
 * OpenAI Live 세션 생성 요청. 지시문·SDP·OpenAI의 오류 문구는 로그에 남기지 않는다.
 */
@Slf4j
@Component
@EnableConfigurationProperties(OpenAiProperties.class)
class OpenAiLiveSessionClient implements LiveSessionClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final int MAX_RESPONSE_BYTES = 1_000_000;

    private static final Pattern QUOTA = Pattern.compile(
            "insufficient_quota|billing|credits|balance|(?:spend|usage)_limit_exceeded", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONCURRENCY = Pattern.compile(
            "concurrent|concurrency|simultaneous", Pattern.CASE_INSENSITIVE);
    private static final Pattern RATE_LIMIT = Pattern.compile("rate.?limit", Pattern.CASE_INSENSITIVE);

    private final OpenAiProperties properties;
    private final JsonMapper jsonMapper;
    // 리다이렉트를 따라가지 않는다(기본값 NEVER). 키가 다른 주소로 나가지 않게
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    OpenAiLiveSessionClient(OpenAiProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public boolean isConfigured() {
        return !properties.getApiKey().isEmpty();
    }

    @Override
    public LiveSessionResult create(LiveSessionRequest request) {
        Map<String, Object> sessionBody = sessionBody(request);
        byte[] requestBody = jsonMapper.writeValueAsBytes(sessionBody);
        URI sessionsUri = endpoint();
        HttpRequest httpRequest = HttpRequest.newBuilder(sessionsUri)
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + properties.getApiKey())
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofByteArray(requestBody))
                .build();
        long endNanos = System.nanoTime() + REQUEST_TIMEOUT.toNanos();
        HttpResponse<InputStream> response = send(httpRequest);
        // 헤더를 받는 데 쓴 시간을 뺀 나머지 안에서 본문을 읽는다
        Duration bodyTimeout = Duration.ofNanos(endNanos - System.nanoTime());
        JsonNode responseBody = readBody(response, bodyTimeout);
        // 4xx·5xx는 LiveSessionRefusedException(4xx면 생성되지 않은 것이 확실)
        requireSuccess(response.statusCode(), responseBody);

        // ID·SDP 검사는 서비스가 한다(ID만 있어도 끊을 수 있어야 하므로)
        String sessionId = responseBody.path("session").path("id").asString("");
        String sdpAnswer = responseBody.path("transport").path("sdp").asString("");
        return LiveSessionResult.of(sessionId, sdpAnswer, properties.getLiveModel(), properties.getLiveVoice());
    }

    private Map<String, Object> sessionBody(LiveSessionRequest request) {
        Map<String, Object> openingContent = Map.of("type", "input_text", "text", request.getOpeningText());
        Map<String, Object> openingMessage = Map.of(
                "type", "message", "role", "developer", "content", List.of(openingContent));

        Map<String, Object> session = new LinkedHashMap<>();
        session.put("model", properties.getLiveModel());
        session.put("instructions", request.getInstructions());
        session.put("audio", Map.of("output", Map.of("voice", properties.getLiveVoice())));
        session.put("store", false);
        session.put("delegation", Map.of("type", "client"));
        session.put("input", List.of(openingMessage));

        Map<String, Object> transport = new LinkedHashMap<>();
        transport.put("type", "webrtc");
        transport.put("sdp", request.getSdpOffer());
        request.getDataChannelId().ifPresent(channelId -> transport.put("dcid", channelId));

        return Map.of("session", session, "transport", transport);
    }

    private HttpResponse<InputStream> send(HttpRequest httpRequest) {
        try {
            return httpClient.send(httpRequest, BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new IllegalStateException("live session request failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("live session request interrupted", e);
        }
    }

    /** 본문을 JSON으로 읽는다. JSON이 아니거나 늦으면 빈 값으로 본다(상태 코드만으로도 실패를 가릴 수 있게) */
    private JsonNode readBody(HttpResponse<InputStream> response, Duration timeout) {
        try {
            byte[] bytes = TimedBodyReader.read(response.body(), MAX_RESPONSE_BYTES, timeout);
            return jsonMapper.readTree(bytes);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("live session response interrupted", e);
        } catch (IOException | RuntimeException e) {
            return jsonMapper.createObjectNode();
        }
    }

    private static void requireSuccess(int status, JsonNode responseBody) {
        if (status >= 200 && status < 300) {
            return;
        }
        if (status < 400) {
            throw new IllegalStateException("unexpected live session status " + status);
        }
        LiveRefusalReason reason = refusalReason(responseBody.path("error"));
        log.warn("[음성 연결] OpenAI가 통화를 거절함 status={} reason={}", status, reason);
        throw new LiveSessionRefusedException(status, reason);
    }

    private static LiveRefusalReason refusalReason(JsonNode error) {
        String code = error.path("code").asString("");
        String type = error.path("type").asString("");
        String message = error.path("message").asString("");
        if (QUOTA.matcher(code + " " + type + " " + message).find()) {
            return LiveRefusalReason.QUOTA;
        }
        if (CONCURRENCY.matcher(message).find()) {
            return LiveRefusalReason.CONCURRENCY;
        }
        if (RATE_LIMIT.matcher(code + " " + message).find()) {
            return LiveRefusalReason.RATE_LIMIT;
        }
        return LiveRefusalReason.OTHER;
    }

    /** 키가 암호화되지 않은 채 나가지 않게 https만 허용한다(테스트용 내 컴퓨터 주소만 http 가능) */
    private URI endpoint() {
        String basePath = properties.getBaseUrl().replaceAll("/+$", "");
        URI endpoint = URI.create(basePath + "/live/sessions");
        boolean loopback = "127.0.0.1".equals(endpoint.getHost()) || "localhost".equals(endpoint.getHost());
        boolean secure = "https".equals(endpoint.getScheme()) || loopback;
        if (!secure) {
            throw new IllegalStateException("here.openai.base-url must be https");
        }
        return endpoint;
    }
}
