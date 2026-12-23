package ur.here.memory.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;

/**
 * 말의 앞뒤 순서. 말한 시각으로 정하고, 같은 시각이면 원문 ID로 정한다.
 */
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MessagePosition implements Comparable<MessagePosition> {

    // UUID.compareTo는 부호 있는 비교라 DB의 uuid 순서와 다르다. 글자로 비교하면 DB와 같다
    private static final Comparator<MessagePosition> ORDER = Comparator
            .comparing((MessagePosition position) -> position.spokenAt)
            .thenComparing(position -> position.messageId.toString());

    private final UUID messageId;
    private final Instant spokenAt;

    public static MessagePosition of(UUID messageId, Instant spokenAt) {
        return new MessagePosition(messageId, spokenAt);
    }

    public boolean isAfter(MessagePosition other) {
        return compareTo(other) > 0;
    }

    @Override
    public int compareTo(MessagePosition other) {
        return ORDER.compare(this, other);
    }
}
