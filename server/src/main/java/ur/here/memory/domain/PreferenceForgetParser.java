package ur.here.memory.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.enums.PreferenceKey;

/**
 * "내 추천 선호는 지워줘"처럼 선호를 지워 달라는 말을 알아낸다. 대상을 분명히 말했을 때만 지운다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PreferenceForgetParser {

    private static final Pattern FORGET = Pattern.compile(
            "(?:은|는|을|를|도)?(?:이제|전부|모두|다)?"
                    + "(?:잊어줘|잊어주세요|잊어|삭제해줘|삭제해주세요|지워줘|지워주세요|기억하지마|기억하지말아줘|기억하지마세요)(?:요)?\\z");
    private static final Pattern LEAD_IN = Pattern.compile("(?:예전에|아까|전에|내가|제가|말한|그|내|나의|제)*");
    private static final Pattern ALL_TOPICS = Pattern.compile(
            "(?:대화(?:방식|스타일)?(?:에대한|관련)?선호(?:도)?|대화방식|대화스타일)");
    private static final Pattern SPEECH_TOPIC = Pattern.compile("(?:말투|존댓말|반말)(?:선호|설정|기억)?");
    private static final Pattern ADDRESS_TOPIC = Pattern.compile("호칭(?:선호|설정|기억)?");
    private static final Pattern HUMOR_TOPIC = Pattern.compile("(?:농담|장난|유머)(?:선호|설정|기억)?");
    /** "내가 조언을 좋아한다고 했던 건": 말했던 선호를 거둔다. 반대 선호로 짐작하지 않는다 */
    private static final Pattern SAID_BEFORE = Pattern.compile(
            "(조언|경청|추천|제안)(?:을|를)?(?:먼저)?(?:받는걸|듣는걸)?(?:좋아|선호|원)한다고"
                    + "(?:했던|한|말했던|말한)(?:것|거|건|말|기억)");
    private static final Pattern SUPPORT_TOPIC = Pattern.compile(
            "(?:조언|경청|고민상담)(?:에대한|관련)?(?:선호(?:도)?|취향|기억)");
    private static final Pattern SUGGESTIONS_TOPIC = Pattern.compile(
            "(?:추천|제안)(?:에대한|관련)?(?:선호(?:도)?|취향|기억)");

    /** 지워 달라는 항목들. 그런 말이 아니면 비어 있다 */
    static List<PreferenceChange> parse(String text) {
        Matcher forget = FORGET.matcher(text);
        if (!forget.find()) {
            return List.of();
        }
        // '잊어줘' 앞부분으로 어떤 선호를 지울지 정한다. 전체 → 항목별 → '내가 ~라고 한 것' 순
        String beforeForget = text.substring(0, forget.start());
        String topic = PreferenceWords.withoutPrefix(LEAD_IN, beforeForget);
        if (PreferenceWords.matches(ALL_TOPICS, topic)) {
            return resetAll();
        }
        if (PreferenceWords.matches(SPEECH_TOPIC, topic)) {
            return resetOnly(PreferenceKey.SPEECH);
        }
        if (PreferenceWords.matches(ADDRESS_TOPIC, topic)) {
            return resetOnly(PreferenceKey.ADDRESS);
        }
        if (PreferenceWords.matches(HUMOR_TOPIC, topic)) {
            return resetOnly(PreferenceKey.HUMOR);
        }
        Matcher saidBefore = SAID_BEFORE.matcher(topic);
        if (saidBefore.matches()) {
            String subject = saidBefore.group(1);
            boolean aboutSuggestions = subject.equals("추천") || subject.equals("제안");
            return resetOnly(aboutSuggestions ? PreferenceKey.SUGGESTIONS : PreferenceKey.SUPPORT);
        }
        if (PreferenceWords.matches(SUPPORT_TOPIC, topic)) {
            return resetOnly(PreferenceKey.SUPPORT);
        }
        if (PreferenceWords.matches(SUGGESTIONS_TOPIC, topic)) {
            return resetOnly(PreferenceKey.SUGGESTIONS);
        }
        return List.of();
    }

    private static List<PreferenceChange> resetAll() {
        List<PreferenceChange> resets = new ArrayList<>();
        for (PreferenceKey preferenceKey : PreferenceKey.values()) {
            PreferenceChange reset = PreferenceChange.reset(preferenceKey);
            resets.add(reset);
        }
        return resets;
    }

    private static List<PreferenceChange> resetOnly(PreferenceKey preferenceKey) {
        PreferenceChange reset = PreferenceChange.reset(preferenceKey);
        return List.of(reset);
    }
}
