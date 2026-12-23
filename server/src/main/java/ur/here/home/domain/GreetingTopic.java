package ur.here.home.domain;

import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import ur.here.home.domain.enums.TopicCategory;
import ur.here.home.domain.enums.TopicContext;

/**
 * AI가 고른 홈 인사 소재. 기억에 실제로 적힌 말인지 확인한 뒤에만 정해 둔 인사말에 넣는다(AI가 쓴 문장은 화면에 내보내지 않는다).
 * "지금 하고 있다"처럼 이어 묻는 인사는 기억에 그 상태가 분명히 적혀 있을 때만 쓴다.
 */
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class GreetingTopic {

    /** 글자로 시작하는 18자 이내의 짧은 이름 */
    private static final Pattern SHORT_NAME = Pattern.compile("\\p{L}[\\p{L} ·-]{0,17}");
    private static final Pattern SENTENCE_BREAK = Pattern.compile("[.!?\\n]");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?]$");

    // 지금 하고 있는지
    private static final Pattern UNCERTAIN = Pattern.compile(
            "않|못|안\\s|아니|아직|모르|언젠가|싶|계획|예정|관심|좋아|추천|만약|다면|다 읽|다 만들|끝냈|완료|그만|멈췄|used to|finished|not |never|"
            + "want to",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern READING = Pattern.compile("읽고 있|읽는 중|읽으며|reading", Pattern.CASE_INSENSITIVE);
    private static final Pattern LISTENING = Pattern.compile("듣고 있|듣는 중|자주 듣|즐겨 듣|listening", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOING = Pattern.compile("하고 있|하는 중|즐겨 한다|꾸준히 한다|매주.*한다|매일.*한다");
    private static final Pattern CRAFTING = Pattern.compile("종이접기|뜨개질|도예|목공");

    // 만들어 보고 싶은 음식
    private static final Pattern COOKING_OVER = Pattern.compile("않|아니|취소|포기|이미|완료|만들어 봤|만들었다");
    private static final Pattern WANTS_TO_COOK = Pattern.compile("만들어\\s?보고 싶|만들고 싶|만들 계획|요리해\\s?보고 싶");

    // 새 취미 찾기
    private static final Pattern EXPLORING_OVER = Pattern.compile("않|아니|취소|포기|이미|정했다|찾았다");
    private static final Pattern EXPLORING = Pattern.compile("찾고 있|고민 중|고르는 중|찾아보고 있");

    private final String memoryId;
    private final String name;
    private final String categoryValue;
    private final String contextValue;
    /** 소재와 상태가 함께 적힌, 기억에서 그대로 옮긴 한 문장 */
    private final String evidence;

    public static GreetingTopic of(String memoryId, String name, String categoryValue, String contextValue, String evidence) {
        return new GreetingTopic(memoryId, name, categoryValue, contextValue, evidence);
    }

    /** 인사말을 만든다. 확인되지 않은 소재면 비어 있다 */
    public Optional<String> headline(GreetingCandidates candidates, GreetingDay day) {
        Optional<TopicCategory> category = TopicCategory.find(categoryValue);
        Optional<TopicContext> context = TopicContext.find(contextValue);
        if (category.isEmpty() || context.isEmpty() || !isSafeName() || !isGrounded(candidates)) {
            return Optional.empty();
        }
        return switch (context.get()) {
            case ONGOING -> ongoingLine(category.get());
            case COOKING_PLAN -> cookingLine(category.get());
            case HOBBY_EXPLORING -> hobbyLine(category.get());
            case PREFERENCE -> Optional.of(category.get().preferenceLine(name, day.getNumber()));
        };
    }

    private boolean isSafeName() {
        return SHORT_NAME.matcher(name).matches() && !GreetingTopicFilter.isPrivate(name);
    }

    /** 근거가 그 기억에 그대로 있고, 소재 이름이 들어간 한 문장인지 */
    private boolean isGrounded(GreetingCandidates candidates) {
        Optional<String> summary = candidates.findSummary(memoryId, name);
        if (summary.isEmpty() || evidence.isBlank()) {
            return false;
        }
        if (!summary.get().contains(evidence) || !evidence.contains(name)) {
            return false;
        }
        String sentence = SENTENCE_END.matcher(evidence.strip()).replaceFirst("");
        return !SENTENCE_BREAK.matcher(sentence).find();
    }

    private Optional<String> ongoingLine(TopicCategory category) {
        if (evidenceHas(UNCERTAIN)) {
            return Optional.empty();
        }
        return switch (category) {
            case BOOK -> lineWhen(evidenceHas(READING), "그 " + name + ",\n어디까지 읽었어?");
            case MUSIC -> lineWhen(evidenceHas(LISTENING), "요즘도 " + name + " 들어?\n좋은 곡 있으면 나도 좀 알자.");
            case CREATIVE, OUTDOORS, GAME -> lineWhen(evidenceHas(DOING), "그 " + name + ", 요즘도 해?\n" + doingQuestion(category));
            case FOOD, PET -> Optional.empty();
        };
    }

    private String doingQuestion(TopicCategory category) {
        boolean crafting = category == TopicCategory.CREATIVE && CRAFTING.matcher(name).find();
        return crafting ? "뭐 만들었는지 얘기 좀 해 봐." : "어땠는지 얘기 좀 해 봐.";
    }

    private Optional<String> cookingLine(TopicCategory category) {
        boolean planned = category == TopicCategory.FOOD && !evidenceHas(COOKING_OVER) && evidenceHas(WANTS_TO_COOK);
        return lineWhen(planned, "그 " + name + ", 만들어 봤어?\n어떻게 됐나 좀 궁금해서.");
    }

    private Optional<String> hobbyLine(TopicCategory category) {
        boolean exploring = category == TopicCategory.CREATIVE && name.contains("취미")
                && !evidenceHas(EXPLORING_OVER) && evidenceHas(EXPLORING);
        return lineWhen(exploring, "취미는 좀 골랐어?\n후보라도 얘기해 봐.");
    }

    private boolean evidenceHas(Pattern pattern) {
        return pattern.matcher(evidence).find();
    }

    private static Optional<String> lineWhen(boolean allowed, String line) {
        return allowed ? Optional.of(line) : Optional.empty();
    }
}
