package ur.here.chat.domain.context;

import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Getter;

/**
 * 대화 분석 AI의 답 그대로. 틀릴 수 있어 바로 쓰지 않고 TurnAnalysis가 실제 대화와 맞는지 확인한다.
 * 회원의 말이 섞여 있어 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@Builder
public final class AnalyzedTurn {

    private final boolean newTopic;
    /** 사람이 아닌 AI의 경험을 묻는 말인지 */
    private final boolean experienceAsked;
    /** 화제가 끊긴 회원의 말(그대로 옮긴 것) */
    private final String topicBreak;
    /** 더 물어볼 만한 내용 */
    private final String openDetail;
    /** 속뜻을 이미 이야기했는지 */
    private final boolean motiveDiscussed;
    /** 우리가 물은 말에 답하지 않고 넘어갔는지 */
    private final boolean questionSkipped;
    @Builder.Default
    private final Optional<TurnCue> turnCue = Optional.empty();
    /** 바로 앞 답변이 농담이었는지 */
    private final boolean previousWit;
    @Builder.Default
    private final Optional<AnalyzedStyle> style = Optional.empty();
    private final String nextSubject;
    private final String toneGuidance;
    /** 판단의 근거로 옮긴 회원의 말 */
    private final String evidence;
    /** 기억을 더 찾아볼 질문 */
    @Builder.Default
    private final List<String> followUpQuestions = List.of();
}
