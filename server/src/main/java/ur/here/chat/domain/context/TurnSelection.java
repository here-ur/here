package ur.here.chat.domain.context;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import ur.here.memory.domain.LearnedPreferences;

/**
 * 이번 답변에 실제로 쓸 신호와 자료. 지시문을 고르는 기준이 된다.
 * 개인 기록이 있어 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@Builder(access = AccessLevel.PRIVATE)
public final class TurnSelection {

    private static final Set<TurnCue> DISCUSSION_CUES = EnumSet.of(TurnCue.ENGAGED, TurnCue.STORY, TurnCue.PERSPECTIVE);
    /** 분위기보다 회원의 부탁이 먼저인 신호 */
    private static final Set<TurnCue> DIRECT_REQUESTS = EnumSet.of(TurnCue.HOLDING, TurnCue.CLOSE, TurnCue.LISTEN);

    /** 방금 회원이 한 말이 있는지. 통화를 시작할 때는 없다 */
    private final boolean userTurn;
    private final boolean casual;
    private final boolean greeting;
    /** 지난 이야기를 다시 가리켰는지 */
    private final boolean recall;
    private final Optional<TurnCue> cue;
    /** 우리가 물은 말을 넘겼는지 */
    private final boolean passed;
    /** 속뜻을 이미 이야기했는지 */
    private final boolean motive;
    private final boolean serious;
    private final boolean witty;
    /** 먼저 떠오른 한마디를 하는 농담인지 */
    private final boolean spontaneous;
    private final boolean plain;
    private final boolean newTopic;
    private final boolean experienceAsked;
    /** 지난 이야기를 답변에 넣지 않는지 */
    private final boolean historySkipped;
    private final String openDetail;
    private final String nextSubject;
    /** 생각을 보탤 부분 */
    private final String angle;
    private final LearnedPreferences preferences;
    private final List<RelatedMemory> memories;
    private final String chatSummary;
    private final String toneGuidance;
    /** 화제가 바뀐 뒤의 말 수. 바뀌지 않았으면 0 */
    private final int activeTurns;

    /** latestText: 방금 회원이 한 말(없으면 빈 글자). previousTalk: 이번 화면 이전의 대화가 있는지 */
    public static TurnSelection of(ConversationContext context, String latestText, boolean previousTalk) {
        TurnAnalysis analysis = context.getAnalysis();
        boolean userTurn = !latestText.isEmpty();
        boolean casual = CasualOpening.isIn(latestText);
        boolean afterChange = userTurn && analysis.getActiveTurns() > 0;
        // 지난 대화를 떠올리는 말이면 이번 말보다 지난 맥락을 우선한다
        boolean recall = previousTalk && !casual && !afterChange && PastReference.isIn(latestText);
        boolean current = userTurn && !casual && !recall && !analysis.isExperienceAsked();

        // 주제가 유지되는 턴에는 화제 전환·동의 재촉 신호를 쓰지 않는다
        Optional<TurnCue> cue = userTurn && !casual ? analysis.getTurnCue() : Optional.empty();
        boolean subjectKept = recall || analysis.isNewTopic();
        if (subjectKept && (is(cue, TurnCue.PIVOT) || is(cue, TurnCue.PRESS_AGREE))) {
            cue = Optional.empty();
        }
        // 질문 넘김·동기 추측 신호는 지금 말에 대해 이야기하는 턴에서만 쓴다
        boolean discussion = current && cue.map(DISCUSSION_CUES::contains).orElse(true);
        boolean passed = (discussion || (current && is(cue, TurnCue.DECLINE))) && analysis.isQuestionSkipped();
        boolean motive = (discussion || (current && is(cue, TurnCue.PRESS_AGREE))) && !afterChange
                && analysis.isMotiveDiscussed();
        boolean storyOrPerspective = is(cue, TurnCue.STORY) || is(cue, TurnCue.PERSPECTIVE);
        if (storyOrPerspective && (!current || passed)) {
            cue = Optional.empty();
            storyOrPerspective = false;
        }

        // 말투 결정: 진지함이 우선이고, 농담은 끈 선호·동기 이야기가 없을 때 이야기·관점 턴에서만
        Optional<TurnStyle> style = current ? analysis.getTurnStyle() : Optional.empty();
        boolean directRequest = cue.map(DIRECT_REQUESTS::contains).orElse(false);
        boolean serious = style.equals(Optional.of(TurnStyle.SERIOUS)) && !directRequest;
        boolean spontaneousStyle = style.equals(Optional.of(TurnStyle.SITUATIONAL_WIT));
        boolean wittyStyle = spontaneousStyle || style.equals(Optional.of(TurnStyle.WIT));
        boolean humorOff = ConversationContext.isHumorOff(context.getPreferences());
        boolean witty = !humorOff && wittyStyle && storyOrPerspective && !motive;
        boolean spontaneous = witty && spontaneousStyle;
        if (serious && (storyOrPerspective || is(cue, TurnCue.PIVOT))) {
            cue = Optional.empty();
        }
        boolean plain = style.equals(Optional.of(TurnStyle.PLAIN)) && discussion;

        // 프롬프트에 넣을 자료 고르기: 화제가 바뀌거나 가벼운 인사면 지난 기록·기억·요약을 뺀다
        boolean historySkipped = casual || afterChange || is(cue, TurnCue.PIVOT) || is(cue, TurnCue.DECLINE);
        boolean summarySkipped = historySkipped || analysis.isNewTopic() || (previousTalk && !recall);
        boolean detailUsed = !afterChange && is(cue, TurnCue.STORY) && !spontaneous && !plain;
        boolean angleUsed = !witty && is(cue, TurnCue.PERSPECTIVE);
        boolean toneSkipped = casual || humorOff || serious || witty || plain || is(cue, TurnCue.LISTEN);
        LearnedPreferences preferences = context.getPreferences();
        return builder()
                .userTurn(userTurn)
                .casual(casual)
                .greeting(CasualOpening.isGreeting(latestText))
                .recall(recall)
                .cue(cue)
                .passed(passed)
                .motive(motive)
                .serious(serious)
                .witty(witty)
                .spontaneous(spontaneous)
                .plain(plain)
                .newTopic(analysis.isNewTopic())
                .experienceAsked(analysis.isExperienceAsked())
                .historySkipped(historySkipped)
                .openDetail(detailUsed ? analysis.getOpenDetail() : "")
                .nextSubject(is(cue, TurnCue.PIVOT) ? analysis.getNextSubject() : "")
                .angle(angleUsed ? analysis.getNextSubject() : "")
                .preferences(casual ? preferences.forOpening() : preferences)
                .memories(historySkipped ? List.of() : context.getMemories())
                .chatSummary(summarySkipped ? "" : context.getChatSummary())
                .toneGuidance(toneSkipped ? "" : analysis.getToneGuidance())
                .activeTurns(analysis.getActiveTurns())
                .build();
    }

    public boolean isCue(TurnCue expected) {
        return is(cue, expected);
    }

    private static boolean is(Optional<TurnCue> cue, TurnCue expected) {
        return cue.equals(Optional.of(expected));
    }
}
