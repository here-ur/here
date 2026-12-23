package ur.here.memory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static ur.here.memory.domain.enums.PreferenceValue.ADVICE_WELCOME;
import static ur.here.memory.domain.enums.PreferenceValue.CASUAL;
import static ur.here.memory.domain.enums.PreferenceValue.LISTEN_FIRST;
import static ur.here.memory.domain.enums.PreferenceValue.NO_TEASING;
import static ur.here.memory.domain.enums.PreferenceValue.OFF;
import static ur.here.memory.domain.enums.PreferenceValue.OMIT;
import static ur.here.memory.domain.enums.PreferenceValue.ON_REQUEST;
import static ur.here.memory.domain.enums.PreferenceValue.POLITE;
import static ur.here.memory.domain.enums.PreferenceValue.WELCOME;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 말에서 대화 선호를 알아내는 규칙. 예문은 Next의 learned-preferences.test.ts와 같다.
 */
class PreferenceParserTest {

    @Test
    void 평소_선호를_배우고_오늘만의_부탁은_넘기고_정정과_삭제를_따른다() {
        LearnedPreferences preferences = LearnedPreferences.empty();

        preferences = afterSaying(preferences, "오늘은 그냥 들어줘.");
        assertThat(preferences.isEmpty()).isTrue();

        preferences = afterSaying(preferences, "평소에는 해결책부터 말해 주는 것보다 내 얘기를 먼저 들어주는 게 좋아.");
        preferences = afterSaying(preferences, "팀에서 내 말이 자꾸 잘려.");
        preferences = afterSaying(preferences, "오늘은 예외야. 다음 회의에서 해 볼 방법 하나만 알려줘.");
        assertThat(preferences).isEqualTo(LearnedPreferences.of(List.of(LISTEN_FIRST)));

        preferences = afterSaying(preferences, "생각이 바뀌었어. 앞으로는 내가 고민을 말하면 먼저 방법 하나를 제안해 줘.");
        preferences = afterSaying(preferences, "요즘 회의만 끝나면 진이 빠져.");
        assertThat(preferences).isEqualTo(LearnedPreferences.of(List.of(ADVICE_WELCOME)));

        preferences = afterSaying(preferences, "그 대화 방식 선호는 잊어줘.");
        assertThat(preferences.isEmpty()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            저는 해결책을 먼저 알려 주시는 게 좋아요.     | ADVICE_WELCOME
            난 조언보다 그냥 들어 주는 게 편해.           | LISTEN_FIRST
            난 조언보다 공감이 좋아.                      | LISTEN_FIRST
            앞으로는 조언부터 하지 말고 그냥 들어줘.      | LISTEN_FIRST
            앞으로 내가 먼저 물어볼 때만 조언해 줘.       | LISTEN_FIRST
            저는 먼저 제안받는 게 편해요.                 | WELCOME
            앞으론 먼저 추천해 줘.                        | WELCOME
            난 먼저 추천해 주는 건 부담스러워.            | ON_REQUEST
            앞으로 제안은 먼저 하지 마.                   | ON_REQUEST
            다음부터는 내가 물어볼 때만 추천해 줘.        | ON_REQUEST""")
    void 듣기와_조언_먼저_제안하기를_따로_배운다(String utterance, PreferenceValue expected) {
        assertThat(PreferenceChangeParser.parse(utterance)).containsExactly(PreferenceChange.to(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "오늘은 그냥 들어줘.", "조언해줘.", "추천해줘.", "응", "어", "좋아", "아니",
            "친구가 앞으로는 먼저 조언해 달래.", "내 친구는 평소에 조언보다 들어 주는 게 좋대.",
            "앞으론 먼저 제안해 줘. 라고 친구가 말했어.", "앞으로 먼저 추천해 줘. 친구가 말한 대사야.",
            "친구가 “앞으로는 먼저 추천해 줘.”라고 했어.", "이런 식으로 말했어. 앞으로 먼저 추천해 줘.",
            "평소에 조언을 받는 게 좋다는 건 아니야.", "평소에 먼저 제안받는 게 싫지는 않아.",
            "난 내가 먼저 추천해 주는 게 좋아.", "저는 추천하는 걸 좋아해요.",
            "나는 남에게 조언하는 걸 좋아해.", "나는 조언해 주는 걸 좋아해.",
            "그렇게 말하면 내가 좋겠어?", "나는 먼저 추천해 주는 게 좋아?!",
            "오늘만 먼저 추천해 줘.", "오늘은 예외야. 그냥 들어주는 게 좋아.",
            "방법을 말해 줘서 고마워.", "그 얘기 들어줘서 고마워.", "추천한 노래 좋아.",
            "내가 원할 때만 해 줘.", "앞으로 물어볼 때만 해줘.", "내 선호는 뭐게?",
            "내가 음악 듣는 걸 좋아해.", "이제는 그거 잘 모르겠어."})
    void 한_번뿐인_부탁이나_막연한_대답_남의_말은_배우지_않는다(String utterance) {
        assertThat(PreferenceChangeParser.parse(utterance)).isEmpty();
        assertThat(PreferenceFeedbackParser.parse(utterance)).isEmpty();
    }

    @Test
    void 대화_방식_선호를_잊어_달라고_하면_모든_항목을_지운다() {
        List<PreferenceChange> changes = PreferenceChangeParser.parse("그 대화 방식 선호는 잊어줘.");

        assertThat(changes).extracting(PreferenceChange::getKey).containsExactly(PreferenceKey.values());
        assertThat(changes).allMatch(change -> change.getValue().isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            내 추천 선호는 지워줘.                     | SUGGESTIONS
            내가 추천을 선호한다고 한 건 잊어줘.       | SUGGESTIONS
            조언에 대한 선호는 이제 잊어줘.            | SUPPORT
            내가 조언을 좋아한다고 했던 건 잊어줘.     | SUPPORT
            말투 설정 지워줘                           | SPEECH""")
    void 이름을_말한_항목만_지운다(String utterance, PreferenceKey expected) {
        assertThat(PreferenceChangeParser.parse(utterance)).containsExactly(PreferenceChange.reset(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"친구가 추천을 선호한다고 한 건 잊어줘.", "친구의 추천 취향은 잊어줘.", "그 얘기는 잊어줘."})
    void 친구의_선호나_다른_이야기를_잊어_달라는_말로는_지우지_않는다(String utterance) {
        assertThat(PreferenceChangeParser.parse(utterance)).isEmpty();
    }

    @Test
    void 항목_하나를_지워도_다른_항목과_원래_선호는_그대로다() {
        LearnedPreferences original = LearnedPreferences.of(List.of(ADVICE_WELCOME, WELCOME));

        LearnedPreferences changed = afterSaying(original, "내 추천 선호는 지워줘.");

        assertThat(changed).isEqualTo(LearnedPreferences.of(List.of(ADVICE_WELCOME)));
        assertThat(original).isEqualTo(LearnedPreferences.of(List.of(ADVICE_WELCOME, WELCOME)));
    }

    @Test
    void 한_번에_여러_번_고쳐_말하면_마지막_말을_따른다() {
        assertThat(PreferenceChangeParser.parse("앞으로 먼저 제안해 줘. 아니, 다음부터는 내가 물어볼 때만 추천해 줘."))
                .containsExactly(PreferenceChange.to(ON_REQUEST));
        assertThat(PreferenceChangeParser.parse("반말하지 마. 우리 그냥 말 놓자."))
                .containsExactly(PreferenceChange.to(CASUAL));
    }

    @Test
    void 이어_말한_부탁은_모두_알아들었을_때만_배운다() {
        assertThat(PreferenceChangeParser.parse("존댓말 써 줘, 농담은 하지 마"))
                .containsExactly(PreferenceChange.to(POLITE), PreferenceChange.to(OFF));
        assertThat(PreferenceChangeParser.parse("존댓말 써 줘, 창문 좀 열어 줘")).isEmpty();
        assertThat(PreferenceChangeParser.parse("앞으로 먼저 추천해 줘,")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            먼저 추천해 주니까 편했어.                        | WELCOME
            방금 먼저 제안해 줘서 좀 편하더라.                | WELCOME
            방법을 정리해 주니까 도움 됐어.                   | ADVICE_WELCOME
            그냥 들어줘서 한결 편했어.                        | LISTEN_FIRST
            들어줘서 내 마음을 추스르기가 훨씬 수월했어.      | LISTEN_FIRST
            먼저 추천하니까 부담스러웠어.                     | ON_REQUEST
            그렇게 먼저 추천해 주니까 불편했어.               | ON_REQUEST""")
    void 답변_방식과_그에_대한_평가를_함께_말하면_반응으로만_본다(String utterance, PreferenceValue expected) {
        assertThat(PreferenceFeedbackParser.parse(utterance)).containsExactly(expected);
        assertThat(PreferenceChangeParser.parse(utterance)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "응.", "좋았어.", "그랬구나.", "그냥 들어줘서 고마워.", "먼저 추천해줘서 고마워.",
            "친구가 먼저 추천해주니까 편했어.", "내가 먼저 추천하니까 편했어.",
            "그 노래가 편했어.", "그냥 들어줘서 걔가 편했대.", "방법을 정리해 주니까 도움이 안 됐어.",
            "먼저 추천하니까 좋았다는 말은 아니야.", "먼저 추천하니까 부담스럽지 않았어.",
            "오늘만 예외야. 먼저 추천해 주니까 편했어.", "앞으로는 방법을 정리해 줘.",
            "다음에 먼저 추천해 주면 좋을까?", "방법을 정리해 주니까 도움이 됐어?",
            "들어줘서 내 마음을 추스르기가 쉬웠던 건 아니야.", "친구가 들어줘서 내 마음을 추스르기가 수월했어."})
    void 막연한_감사나_남의_경험_부정은_반응으로_보지_않는다(String utterance) {
        assertThat(PreferenceFeedbackParser.parse(utterance)).isEmpty();
    }

    @Test
    void 같은_말에서_직접_정하거나_지운_항목은_반응에서_뺀다() {
        String corrected = "먼저 추천해 주니까 편했어. 앞으로는 내가 원할 때만 추천해 줘.";

        assertThat(PreferenceChangeParser.parse(corrected)).containsExactly(PreferenceChange.to(ON_REQUEST));
        assertThat(PreferenceFeedbackParser.parse(corrected)).isEmpty();
        assertThat(PreferenceFeedbackParser.parse("방법을 정리해 주니까 도움 됐어. 내 조언 선호는 잊어줘.")).isEmpty();
        assertThat(PreferenceFeedbackParser.parse("방법을 정리해 주니까 도움 됐어. 내 추천 선호는 잊어줘."))
                .containsExactly(ADVICE_WELCOME);
    }

    @Test
    void 반응이_엇갈리면_배우지_않는다() {
        assertThat(PreferenceFeedbackParser.parse("먼저 추천해 주니까 편했어. 먼저 추천하니까 부담스러웠어.")).isEmpty();
        assertThat(PreferenceFeedbackParser.parse("먼저 추천해 주니까 편했어. 먼저 추천해 주니까 정말 편했어."))
                .containsExactly(WELCOME);
        assertThat(PreferenceFeedbackParser.parse("먼저 추천하면 편했어. 그냥 들어줘서 한결 편했어."))
                .containsExactly(LISTEN_FIRST);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "그냥 반말하는 사람도 있더라", "친구가 존댓말로 해달래", "동생을 막내라고 부르지 마",
            "오늘은 농담하지 마", "“농담하지 마”라고 하던데", "반말해도 돼?", "오늘은 예외야. 말 놔.",
            "고민할 때 농담하지 마", "ㅋㅋ"})
    void 말투와_호칭은_직접_부탁한_말에서만_배운다(String utterance) {
        assertThat(PreferenceChangeParser.parse(utterance)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            나를 뽀삐라고 부르지 마      | OMIT
            나 “찐친”이라고 부르지 마.   | OMIT
            존댓말 쓰지 마               | CASUAL
            나 놀리지 마                 | NO_TEASING""")
    void 말투와_호칭_농담에_대한_부탁을_배운다(String utterance, PreferenceValue expected) {
        assertThat(PreferenceChangeParser.parse(utterance)).containsExactly(PreferenceChange.to(expected));
    }

    @Test
    void 첫인사에는_말투와_호칭_농담만_쓴다() {
        LearnedPreferences preferences = LearnedPreferences.of(
                List.of(LISTEN_FIRST, WELCOME, POLITE, OMIT, NO_TEASING));

        assertThat(preferences.forOpening()).isEqualTo(LearnedPreferences.of(List.of(POLITE, OMIT, NO_TEASING)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"먼저", "내얘기를", "네가", "그냥 들어", "추천", "앞으로", "대화 "})
    void 같은_말이_길게_이어져도_실패하지_않는다(String word) throws InterruptedException {
        String longText = word.repeat(8000 / word.length());
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Thread requestThread = Thread.ofVirtual().uncaughtExceptionHandler((thread, thrown) -> failure.set(thrown))
                .start(() -> {
                    PreferenceChangeParser.parse(longText + " 해 줘");
                    PreferenceChangeParser.parse("앞으로 " + longText.substring(100) + "들어줘");
                    PreferenceFeedbackParser.parse(longText.substring(100) + "해 주니까 편했어");
                    PreferenceFeedbackParser.parse("먼저 추천해 주니까 " + longText.substring(100));
                });
        requestThread.join();

        assertThat(failure.get()).isNull();
    }

    private static LearnedPreferences afterSaying(LearnedPreferences preferences, String utterance) {
        List<PreferenceChange> changes = PreferenceChangeParser.parse(utterance);
        return preferences.apply(changes);
    }
}
