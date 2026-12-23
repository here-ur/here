package ur.here.home.domain.enums;

import java.util.Optional;

/**
 * 소재에 대해 회원이 밝힌 상태.
 */
public enum TopicContext {

    /** 좋아한다고만 밝힘 */
    PREFERENCE,
    /** 지금 읽고·듣고·하고 있음 */
    ONGOING,
    /** 직접 만들어 보고 싶은 음식이 있음 */
    COOKING_PLAN,
    /** 새 취미를 찾는 중 */
    HOBBY_EXPLORING;

    public String value() {
        return name().toLowerCase();
    }

    /** 소문자 값으로 찾는다. 없는 값이면 비어 있다 */
    public static Optional<TopicContext> find(String value) {
        for (TopicContext context : values()) {
            if (context.value().equals(value)) {
                return Optional.of(context);
            }
        }
        return Optional.empty();
    }
}
