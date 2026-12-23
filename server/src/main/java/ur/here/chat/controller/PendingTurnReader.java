package ur.here.chat.controller;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.domain.dto.PendingTurnRequest;

/**
 * 요청 본문에서 아직 서버에 저장되지 않은 회원의 말(pendingPreferenceTurns)을 읽는다. 형식이 다르면 모두 같은 문구로 거절한다.
 */
final class PendingTurnReader {

    private static final int MAX_TURNS = 16;
    private static final int MAX_TURN_CHARS = 8000;
    private static final int MAX_TOTAL_CHARS = 24_000;
    /** 대화 원문을 보관하는 기간 */
    private static final Duration KEPT = Duration.ofDays(30);
    /** 기기 시계가 조금 빠른 것은 봐준다 */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);
    /** 앱(JavaScript)이 정확히 나타낼 수 있는 가장 큰 정수 */
    private static final double MAX_SAFE_INTEGER = 9_007_199_254_740_991d;
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    // UUID.compareTo는 부호가 있는 수로 비교해 글자 순서와 다르다
    private static final Comparator<PendingTurnRequest> SPOKEN_ORDER = Comparator
            .comparing(PendingTurnRequest::getSpokenAt)
            .thenComparing(turn -> turn.getId().toString());

    private PendingTurnReader() {
    }

    /** 말한 순서로 돌려준다. 보관 기간이 지났거나 미래의 말은 뺀다. 값이 없으면 빈 목록 */
    static List<PendingTurnRequest> read(JsonNode turnNodes, Instant now) {
        if (turnNodes.isMissingNode()) {
            return List.of();
        }
        if (!turnNodes.isArray() || turnNodes.size() > MAX_TURNS) {
            throw invalid();
        }
        List<PendingTurnRequest> turns = new ArrayList<>();
        Set<UUID> ids = new HashSet<>();
        int totalChars = 0;
        for (JsonNode turnNode : turnNodes) {
            PendingTurnRequest turn = readTurn(turnNode);
            totalChars += turn.getContent().length();
            if (!ids.add(turn.getId()) || totalChars > MAX_TOTAL_CHARS) {
                throw invalid();
            }
            Instant spokenAt = turn.getSpokenAt();
            boolean kept = spokenAt.isAfter(now.minus(KEPT)) && !spokenAt.isAfter(now.plus(CLOCK_SKEW));
            if (kept) {
                turns.add(turn);
            }
        }
        turns.sort(SPOKEN_ORDER);
        return turns;
    }

    private static PendingTurnRequest readTurn(JsonNode node) {
        JsonNode id = node.path("id");
        JsonNode content = node.path("content");
        boolean validId = id.isString() && UUID_TEXT.matcher(id.asString()).matches();
        boolean validContent = content.isString() && !content.asString().isBlank()
                && content.asString().length() <= MAX_TURN_CHARS;
        if (!validId || !validContent) {
            throw invalid();
        }
        UUID turnId = UUID.fromString(id.asString());
        return PendingTurnRequest.of(turnId, content.asString(), readSpokenAt(node.path("at")));
    }

    private static Instant readSpokenAt(JsonNode at) {
        double millis = at.isNumber() ? at.asDouble() : Double.NaN;
        boolean wholeNumber = millis == Math.rint(millis) && Math.abs(millis) <= MAX_SAFE_INTEGER;
        if (!wholeNumber) {
            throw invalid();
        }
        return Instant.ofEpochMilli((long) millis);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_MESSAGES);
    }
}
