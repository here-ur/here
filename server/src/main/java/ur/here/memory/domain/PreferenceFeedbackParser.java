package ur.here.memory.domain;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * "먼저 추천해 주니까 편했어"처럼 답변 방식에 대한 반응을 알아낸다. 한 번으로는 선호가 되지 않는 관찰이다.
 * 어떤 방식이었는지와 사용자의 평가가 한 문장에 함께 있어야 한다. 정규식은 Next(learned-preferences.ts)와 같다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PreferenceFeedbackParser {

    private static final Pattern EXCEPTION = Pattern.compile("오늘만|이번만|이번에만|예외|가정하면");
    private static final Pattern LEAD_IN = Pattern.compile(
            "(?:근데|아까|방금|그렇게|오늘은?|이번에|네가|니가|너가)*");
    private static final Pattern ACTION_AND_REACTION = Pattern.compile(
            "(.+?)(?:주니까|주니|줘서|주셔서|주시니까|하니까|해서)(.+)");
    private static final Pattern POSITIVE = Pattern.compile(
            "(?:정말|좀|꽤|한결|훨씬|진짜|되게|마음이|나는|전|저는|나한텐|저한텐)*"
                    + "(?:편했어|편했네|편하더라|편안했어|도움(?:이)?(?:됐어|되더라|됐네)|좋았어|좋더라|안심됐어)(?:요)?");
    private static final Pattern UNWELCOME = Pattern.compile(
            "(?:조금|좀|꽤|오히려|너무|되게|솔직히|나는|저는|나한텐|저한텐)*"
                    + "(?:부담(?:이)?됐어|부담스러웠어|부담스럽더라|부담되더라|불편했어|불편하더라)(?:요)?");
    private static final Pattern CALMER = Pattern.compile(
            "(?:내|제)?마음(?:을)?(?:추스르|가라앉히|진정시키)기(?:가)?(?:조금|한결|훨씬|더)*(?:수월했어|쉬웠어)(?:요)?");
    private static final Pattern CONCRETE_ADVICE = Pattern.compile(
            "(?:먼저|구체적으로|직접|하나씩|차근차근)*(?:방법|해결책|조언)(?:을|를)?(?:하나|한가지|먼저)?"
                    + "(?:정리해|알려|제안해|제시해|말해|해)");

    /** 같은 말에서 직접 설정하거나 지운 항목은 빼고, 반응이 엇갈린 항목도 뺀다 */
    public static List<PreferenceValue> parse(String userText) {
        String textWithoutSpaces = PreferenceWords.withoutSpaces(userText);
        if (PreferenceWords.contains(EXCEPTION, textWithoutSpaces)) {
            return List.of();
        }
        Set<PreferenceKey> excludedKeys = new HashSet<>();
        // 같은 발화에 명시적 변경·망각이 있으면 그 항목의 피드백은 무시한다
        for (PreferenceChange change : PreferenceChangeParser.parse(userText)) {
            excludedKeys.add(change.getKey());
        }
        Map<PreferenceKey, PreferenceValue> observedValues = new LinkedHashMap<>();
        for (String sentence : PreferenceWords.sentencesOf(userText)) {
            Optional<PreferenceValue> feedback = parseSentence(sentence);
            if (feedback.isEmpty() || excludedKeys.contains(feedback.get().getKey())) {
                continue;
            }
            PreferenceValue observedValue = feedback.get();
            PreferenceKey key = observedValue.getKey();
            PreferenceValue previousValue = observedValues.put(key, observedValue);
            // 한 발화에서 같은 항목의 반응이 엇갈리면 보류한다
            if (previousValue != null && previousValue != observedValue) {
                observedValues.remove(key);
                excludedKeys.add(key);
            }
        }
        return List.copyOf(observedValues.values());
    }

    private static Optional<PreferenceValue> parseSentence(String sentence) {
        if (PreferenceWords.isQuestion(sentence)) {
            return Optional.empty();
        }
        String textWithoutMarks = PreferenceWords.withoutSpacesAndMarks(sentence);
        String text = PreferenceWords.withoutPrefix(LEAD_IN, textWithoutMarks);
        Matcher actionAndReaction = ACTION_AND_REACTION.matcher(text);
        if (!actionAndReaction.matches()) {
            return Optional.empty();
        }
        String action = actionAndReaction.group(1);
        String reaction = actionAndReaction.group(2);
        boolean positive = PreferenceWords.matches(POSITIVE, reaction);
        boolean unwelcome = PreferenceWords.matches(UNWELCOME, reaction);

        boolean suggestedFirst = action.contains("먼저") && PreferenceWords.matches(PreferenceWords.SUGGESTION, action);
        if (suggestedFirst && positive) {
            return Optional.of(PreferenceValue.WELCOME);
        }
        if (suggestedFirst && unwelcome) {
            return Optional.of(PreferenceValue.ON_REQUEST);
        }
        boolean listened = PreferenceWords.matches(PreferenceWords.LISTEN, action);
        boolean calmer = PreferenceWords.matches(CALMER, reaction);
        if (listened && (positive || calmer)) {
            return Optional.of(PreferenceValue.LISTEN_FIRST);
        }
        if (positive && PreferenceWords.matches(CONCRETE_ADVICE, action)) {
            return Optional.of(PreferenceValue.ADVICE_WELCOME);
        }
        return Optional.empty();
    }
}
