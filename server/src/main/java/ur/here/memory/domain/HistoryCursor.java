package ur.here.memory.domain;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 이전 대화를 어디까지 보여 줬는지: 보여 준 원문 중 가장 오래된 것이 만들어진 시각과 ID.
 * 다음 쪽은 이보다 더 과거의 원문이다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class HistoryCursor {

    private static final Pattern MESSAGE_ID_FORMAT =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final Instant createdAt;
    private final UUID messageId;

    public static HistoryCursor of(Instant createdAt, UUID messageId) {
        return new HistoryCursor(createdAt, messageId);
    }

    /** 앱이 돌려보낸 위치를 읽는다. 둘 다 비었으면 첫 쪽이라 없음, 하나만 있거나 형식이 틀리면 오류 */
    public static Optional<HistoryCursor> parse(String createdAtText, String messageIdText) {
        boolean noCreatedAt = createdAtText == null || createdAtText.isEmpty();
        boolean noMessageId = messageIdText == null || messageIdText.isEmpty();
        if (noCreatedAt && noMessageId) {
            return Optional.empty();
        }
        if (noCreatedAt || noMessageId || !MESSAGE_ID_FORMAT.matcher(messageIdText).matches()) {
            throw new BusinessException(ErrorCode.INVALID_HISTORY_CURSOR);
        }
        Instant createdAt = parseTime(createdAtText);
        UUID messageId = UUID.fromString(messageIdText);
        return Optional.of(new HistoryCursor(createdAt, messageId));
    }

    /** Next가 준 위치(+00:00)와 Spring이 준 위치(Z)를 모두 읽는다 */
    private static Instant parseTime(String createdAtText) {
        try {
            return OffsetDateTime.parse(createdAtText).toInstant();
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_HISTORY_CURSOR, e);
        }
    }
}
