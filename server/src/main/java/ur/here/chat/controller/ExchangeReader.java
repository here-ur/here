package ur.here.chat.controller;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import ur.here.chat.domain.reply.ExchangeRequest;

/**
 * 요청 본문의 history(주고받은 말을 저장할 ID와 시각)를 읽는다.
 * 저장은 대화에 덧붙는 일이라 형식이 달라도 거절하지 않고 저장만 하지 않는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ExchangeReader {

    static final String VERSION_HEADER = "x-here-history";
    /** 답의 시각을 앱이 정한다 */
    private static final String APP_TIME_VERSION = "v1";
    /** 답의 시각을 서버가 정한다 */
    private static final String SERVER_TIME_VERSION = "v2";
    /** 앱(JavaScript)이 정확히 나타낼 수 있는 가장 큰 정수 */
    private static final double MAX_SAFE_INTEGER = 9_007_199_254_740_991d;
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    /** version은 VERSION_HEADER 값. 저장을 앱이 하는 예전 앱에는 없다 */
    static Optional<ExchangeRequest> read(JsonNode history, String version) {
        boolean appTime = APP_TIME_VERSION.equals(version);
        boolean serverTime = SERVER_TIME_VERSION.equals(version);
        JsonNode userAt = history.path("userAt");
        JsonNode assistantAt = history.path("assistantAt");
        boolean valid = isUuid(history.path("batchId")) && isUuid(history.path("userMessageId"))
                && isUuid(history.path("assistantMessageId")) && isTime(userAt) && isTime(assistantAt);
        if (!valid || (!appTime && !serverTime)) {
            return Optional.empty();
        }
        Optional<Instant> decidedAt = appTime ? Optional.of(instantOf(assistantAt)) : Optional.empty();
        UUID batchId = uuidOf(history, "batchId");
        UUID userMessageId = uuidOf(history, "userMessageId");
        UUID assistantMessageId = uuidOf(history, "assistantMessageId");
        Instant userSpokenAt = instantOf(userAt);
        ExchangeRequest exchangeRequest = ExchangeRequest.builder()
                .batchId(batchId)
                .userMessageId(userMessageId)
                .assistantMessageId(assistantMessageId)
                .userAt(userSpokenAt)
                .assistantAt(decidedAt)
                .build();
        return Optional.of(exchangeRequest);
    }

    private static boolean isUuid(JsonNode node) {
        return node.isString() && UUID_TEXT.matcher(node.asString()).matches();
    }

    private static boolean isTime(JsonNode node) {
        return node.isNumber() && Math.abs(node.asDouble()) <= MAX_SAFE_INTEGER;
    }

    private static UUID uuidOf(JsonNode history, String name) {
        String text = history.path(name).asString();
        return UUID.fromString(text);
    }

    private static Instant instantOf(JsonNode millis) {
        return Instant.ofEpochMilli((long) millis.asDouble());
    }
}
