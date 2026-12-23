package ur.here.home.domain.enums;

import java.util.Optional;

/**
 * 홈 인사로 꺼내도 되는 소재 종류와, 좋아한다고만 밝힌 소재에 건네는 인사 두 가지(하루씩 번갈아 쓴다).
 */
public enum TopicCategory {

    /** 게임 */
    GAME("%s 좋아한다며.\n뭐가 그렇게 재밌어?",
            "%s 말고 꽂힌 게임 있어?\n나도 좀 알자."),
    /** 음악 */
    MUSIC("%s 좋아한다며.\n한 곡만 골라 봐.",
            "%s 말고\n새로 꽂힌 음악은?"),
    /** 책 */
    BOOK("%s 좋아한다며.\n어느 부분이 좋았어?",
            "%s 같은 책 또 찾았어?\n뭐가 눈에 들어오는데."),
    /** 음식 */
    FOOD("%s 좋아한다며.\n먹는 취향은 확실하네.",
            "%s 말고\n요즘 먹고 싶은 건?"),
    /** 야외활동 */
    OUTDOORS("%s 좋아한다며.\n어떤 점이 좋은데?",
            "%s 말고\n해보고 싶은 것도 있어?"),
    /** 창작·취미 */
    CREATIVE("%s 좋아한다며.\n뭐가 그렇게 재밌어?",
            "%s 말고 눈여겨본 거 있어?\n얘기 좀 해 봐."),
    /** 반려동물 */
    PET("%s 좋아한다며.\n취향 좀 들어 보자.",
            "%s 어떤 모습이 좋은데?\n좀 궁금해서.");

    private final String evenDayLine;
    private final String oddDayLine;

    TopicCategory(String evenDayLine, String oddDayLine) {
        this.evenDayLine = evenDayLine;
        this.oddDayLine = oddDayLine;
    }

    public String value() {
        return name().toLowerCase();
    }

    /** 좋아하는 소재를 묻는 인사 */
    public String preferenceLine(String topic, long dayNumber) {
        String line = dayNumber % 2 == 0 ? evenDayLine : oddDayLine;
        return line.formatted(topic);
    }

    /** 소문자 값으로 찾는다. 없는 값이면 비어 있다 */
    public static Optional<TopicCategory> find(String value) {
        for (TopicCategory category : values()) {
            if (category.value().equals(value)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }
}
