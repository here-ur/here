package ur.here.memory.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 사용자가 직접 말한 대화 선호를 알아낸다(AI를 쓰지 않는다). 알아듣지 못한 말은 지금 선호를 그대로 둔다.
 * 오늘만의 부탁, 질문, 남의 말, 남의 선호는 배우지 않는다. 정규식은 Next(learned-preferences.ts)와 같다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PreferenceChangeParser {

    /** 앞으로 계속 그렇게 해 달라는 말머리 */
    private static final Pattern ONGOING = Pattern.compile(
            "(?:앞으로(?:는|도|부턴|부터는)?|앞으론|다음부터(?:는|도)?|다음부턴|이제부터(?:는)?|이제부턴|이제는|이젠|항상|언제나)");
    private static final Pattern USUAL = Pattern.compile(
            "(?:평소(?:에는|에는요|엔|에도|에|는)?|보통(?:은|때는)?|원래(?:는)?|대체로)");
    private static final Pattern DURING_CONCERN = Pattern.compile(
            "(?:(?:내가|제가)?(?:고민(?:이|거리가)?있을때"
                    + "|(?:고민|힘든일|속상한일)(?:을|를)?(?:너한테|네게)?(?:얘기|이야기|말)(?:할때|하면)"
                    + "|(?:힘들|속상할)때))(?:에는|엔|는|마다)?");
    private static final Pattern SELF = Pattern.compile("(?:나는|난|저는|전)");
    private static final Pattern TEMPORARY = Pattern.compile("오늘|이번|지금|당장|잠깐|딱한번|어제|그때만");
    private static final Pattern FILLER = Pattern.compile("(?:사실은?|솔직히|근데|아니요|아니|생각이바뀌었어)");

    private static final Pattern OPINION = Pattern.compile(
            "(?:주(?:는|시는)|받는|듣는|받을수있는)?(?:쪽이|편이|것이|것을|게|걸|거를|것은|거가|거)?(?:좀|더|훨씬)?"
                    + "(?:좋아(?:해)?|편해|편안해|선호해)(?:요)?\\z");
    private static final Pattern DIRECTIVE = Pattern.compile(
            "(?:줘|주세요|주면좋겠어|주셨으면좋겠어|줬으면좋겠어)(?:요)?\\z");
    private static final Pattern EXPLICIT_SCOPE = Pattern.compile("보다는?|대신|말고|선호해|나한테|내게|저한테|제게");
    /** 조언해 주는 일을 좋아한다는 말은 조언을 받고 싶다는 뜻이 아니다 */
    private static final Pattern LIKES_GIVING = Pattern.compile("(?:해주는|들어주는)(?:걸|것을)좋아해");
    private static final Pattern GIVEN_TO_ME = Pattern.compile("네가|니가|너가|나한테|내얘기|내게");

    // 행동 전체가 맞아야 한다. 일부만 보면 남의 이야기나 "추천해 주는 게 좋다는 뜻은 아니야"도 걸린다
    private static final Pattern COMPARED_ADVICE = Pattern.compile(
            "(?:조언|해결책|해법|방법|답)(?:은|을|를)?(?:부터|먼저)?(?:말해주는|말하기|제시하는|하는|하지|주는|듣는)?"
                    + "(?:것|거)?(?:보다는|보다|보단|대신|말고)");
    private static final Pattern COMPARED_LISTENING = Pattern.compile(
            "(?:그냥)?(?:들어주는|듣는)(?:것|거)?(?:보다는|보다|대신|말고)");
    private static final Pattern EMPATHY = Pattern.compile("공감(?:이|해)?");
    private static final Pattern ADVICE = Pattern.compile(
            "(?:우선|먼저|바로|솔직하게|차라리|구체적인|현실적인|내게|제게|나한테|저한테)*(?:조언|해결책|방법|해법)"
                    + "(?:을|를|이|부터)?(?:한가지|하나)?(?:를|라도)?(?:먼저|바로)?(?:말해|알려|제안해|제시해|해|받|듣)?");
    private static final Pattern ADVICE_ON_REQUEST = Pattern.compile(
            "(?:조언(?:은|을)?)?(?:내가|제가)(?:먼저)?(?:물어볼때|부탁할때|원할때)만(?:조언)?(?:을)?(?:해)?");
    private static final Pattern SUGGESTION_ON_REQUEST = Pattern.compile(
            "(?:(?:추천|제안)(?:은|을)?)?(?:내가|제가)?(?:먼저)?"
                    + "(?:(?:부탁|요청|질문)(?:할때|하면)|물어(?:볼때|보면)|원할때)(?:에)?만(?:먼저)?(?:추천|제안)?(?:을|를)?(?:해)?");
    private static final Pattern DECLINE_SUGGESTION = Pattern.compile(
            "(?:(?:네가|니가|너가|먼저|자꾸|불쑥|계속))*(?:추천|제안)(?:을)?(?:먼저)?(?:해주는|하는|받는)"
                    + "(?:것은|건|게|건좀|게좀|건조금)?(?:부담스러워|부담돼|싫어|불편해|별로야)(?:요)?");
    private static final Pattern AVOID_SUGGESTION = Pattern.compile(
            "(?:먼저)?(?:추천|제안)(?:은|는|을)?(?:먼저)?(?:하지|해주지)(?:말아줘|말아주세요|말아줘요|마|마세요)");

    /** 따옴표를 쓴 말은 배우지 않지만, 말 전체가 그 호칭을 거절하는 것이면 배운다 */
    private static final Pattern QUOTED_NAME_REFUSED = Pattern.compile(
            "\\s*(?:앞으로(?:는)?\\s*)?(?:나를?|저를?)?\\s*[“‘\"'][가-힣a-zA-Z]{1,12}[”’\"'](?:이)?라고"
                    + "\\s*부르지\\s*(?:마|마세요|말아\\s*줘|말아\\s*주세요)[. !]*", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern REQUEST_COMMA = Pattern.compile(
            "(?<=줘|마|주세요|마세요|돼)[,，]\\s*", Pattern.UNICODE_CHARACTER_CLASS);

    /** 항목마다 마지막에 한 말이 이긴다 */
    public static List<PreferenceChange> parse(String userText) {
        // "○○라고 부르지 마"는 문장 나누기 전에 본다(따옴표 안에 마침표가 있을 수 있어서)
        if (PreferenceWords.matches(QUOTED_NAME_REFUSED, userText)) {
            return changeTo(PreferenceValue.OMIT);
        }
        boolean temporaryTurn = PreferenceWords.contains(TEMPORARY, userText);
        // 한 발화 안에서 같은 항목을 여러 번 바꾸면 마지막 정정만 남긴다
        Map<PreferenceKey, PreferenceChange> lastChanges = new LinkedHashMap<>();
        for (String sentence : PreferenceWords.sentencesOf(userText)) {
            for (PreferenceChange change : parseSentence(sentence, temporaryTurn)) {
                lastChanges.put(change.getKey(), change);
            }
        }
        return List.copyOf(lastChanges.values());
    }

    /** "존댓말 써 줘, 농담은 하지 마"처럼 이어 말한 부탁은 나눠서 본다. 하나라도 알아듣지 못하면 문장 전체를 넘긴다 */
    private static List<PreferenceChange> parseSentence(String sentence, boolean temporaryTurn) {
        // 쉼표 뒤가 비어 있어도 한 부분으로 센다(-1). 그 부분을 알아듣지 못하므로 문장을 넘긴다
        String[] requests = REQUEST_COMMA.split(sentence, -1);
        List<PreferenceChange> sentenceChanges = new ArrayList<>();
        for (String request : requests) {
            List<PreferenceChange> requestChanges = parseRequest(request, temporaryTurn);
            if (requestChanges.isEmpty()) {
                return List.of();
            }
            sentenceChanges.addAll(requestChanges);
        }
        return sentenceChanges;
    }

    private static List<PreferenceChange> parseRequest(String request, boolean temporaryTurn) {
        if (PreferenceWords.isQuestion(request)) {
            return List.of();
        }
        String text = PreferenceWords.withoutSpacesAndMarks(request);
        List<PreferenceChange> resets = PreferenceForgetParser.parse(text);
        if (!resets.isEmpty()) {
            return resets;
        }
        if (PreferenceWords.contains(TEMPORARY, text)) {
            return List.of();
        }

        Scope scope = Scope.of(text);
        if (temporaryTurn && !scope.standing) {
            return List.of();
        }
        Optional<PreferenceChange> styleRequest = StyleRequestParser.parse(scope.rest);
        if (styleRequest.isPresent() && !scope.duringConcern) {
            return List.of(styleRequest.get());
        }
        boolean declined = PreferenceWords.matches(DECLINE_SUGGESTION, scope.rest);
        boolean avoided = scope.standing && PreferenceWords.matches(AVOID_SUGGESTION, scope.rest);
        if (declined || avoided) {
            return changeTo(PreferenceValue.ON_REQUEST);
        }
        return parseSupport(scope);
    }

    /** 듣기·조언·추천에 대한 바람. 자기 평가("…가 좋아")이거나, 계속 그렇게 해 달라는 부탁이어야 한다 */
    private static List<PreferenceChange> parseSupport(Scope scope) {
        String text = scope.rest;
        Optional<String> wantedAction = findWantedAction(text, scope.standing);
        if (wantedAction.isEmpty()) {
            return List.of();
        }
        // 평소·앞으로처럼 범위를 밝힌 본인 요청만 선호로 본다(일회 요청, 남에게 조언하기 좋아함은 제외)
        boolean explicitScope = scope.standing || scope.personal || PreferenceWords.contains(EXPLICIT_SCOPE, text);
        boolean likesGiving = PreferenceWords.contains(LIKES_GIVING, text) && !PreferenceWords.contains(GIVEN_TO_ME, text);
        if (!explicitScope || likesGiving) {
            return List.of();
        }

        // 더 구체적인 규칙부터 본다: '물어볼 때만' → 듣기 → 조언 → 먼저 제안
        String action = wantedAction.get();
        if (action.contains("조언") && PreferenceWords.matches(ADVICE_ON_REQUEST, action)) {
            return changeTo(PreferenceValue.LISTEN_FIRST);
        }
        boolean aboutSuggestion = action.contains("추천") || action.contains("제안");
        if (aboutSuggestion && PreferenceWords.matches(SUGGESTION_ON_REQUEST, action)) {
            return changeTo(PreferenceValue.ON_REQUEST);
        }
        if (wantsListening(action)) {
            return changeTo(PreferenceValue.LISTEN_FIRST);
        }
        String actionOverListening = PreferenceWords.withoutPrefix(COMPARED_LISTENING, action);
        if (PreferenceWords.matches(ADVICE, actionOverListening)) {
            return changeTo(PreferenceValue.ADVICE_WELCOME);
        }
        boolean askedAhead = scope.future || action.contains("먼저");
        if (askedAhead && PreferenceWords.matches(PreferenceWords.SUGGESTION, action)) {
            return changeTo(scope.duringConcern ? PreferenceValue.ADVICE_WELCOME : PreferenceValue.WELCOME);
        }
        return List.of();
    }

    /** "…가 좋아", "…해 줘"에서 앞의 행동만 꺼낸다 */
    private static Optional<String> findWantedAction(String text, boolean standing) {
        Matcher opinion = OPINION.matcher(text);
        if (opinion.find()) {
            String action = text.substring(0, opinion.start());
            return Optional.of(action);
        }
        Matcher directive = DIRECTIVE.matcher(text);
        if (standing && directive.find()) {
            String action = text.substring(0, directive.start());
            return Optional.of(action);
        }
        return Optional.empty();
    }

    private static boolean wantsListening(String action) {
        String actionOverAdvice = PreferenceWords.withoutPrefix(COMPARED_ADVICE, action);
        if (PreferenceWords.matches(PreferenceWords.LISTEN, actionOverAdvice)) {
            return true;
        }
        boolean compared = !actionOverAdvice.equals(action);
        return compared && PreferenceWords.matches(EMPATHY, actionOverAdvice);
    }

    private static List<PreferenceChange> changeTo(PreferenceValue preferenceValue) {
        PreferenceChange change = PreferenceChange.to(preferenceValue);
        return List.of(change);
    }

    /** 말머리("앞으로는", "평소에", "나는")에서 알아낸 범위와, 말머리를 뗀 나머지 */
    private static final class Scope {

        private String rest;
        /** 이번만이 아니라 계속 그렇게 해 달라는 말인지 */
        private boolean standing;
        private boolean future;
        private boolean duringConcern;
        private boolean personal;

        private static Scope of(String text) {
            Scope scope = new Scope();
            scope.rest = PreferenceWords.withoutPrefix(FILLER, text);
            boolean found = true;
            while (found) {
                found = scope.readPrefix();
            }
            return scope;
        }

        /** 말머리 하나를 뗀다. 더 없으면 false */
        private boolean readPrefix() {
            if (skip(ONGOING)) {
                future = true;
                standing = true;
                return true;
            }
            if (skip(USUAL)) {
                standing = true;
                return true;
            }
            if (skip(DURING_CONCERN)) {
                duringConcern = true;
                standing = true;
                return true;
            }
            if (skip(SELF)) {
                personal = true;
                return true;
            }
            return false;
        }

        private boolean skip(Pattern prefix) {
            String withoutPrefix = PreferenceWords.withoutPrefix(prefix, rest);
            boolean found = !withoutPrefix.equals(rest);
            rest = withoutPrefix;
            return found;
        }
    }
}
