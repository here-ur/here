package ur.here.chat.domain.context;

import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import ur.here.chat.domain.ChatMessage;

/**
 * 이번 말을 어떻게 받을지 정한 결과. AI의 분석 중 실제 대화와 맞는 것만 남아 있다.
 * 회원의 말이 섞일 수 있어 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@Builder(access = AccessLevel.PACKAGE, toBuilder = true)
public final class TurnAnalysis {

    private final boolean newTopic;
    @Builder.Default
    private final Optional<TurnCue> turnCue = Optional.empty();
    @Builder.Default
    private final Optional<TurnStyle> turnStyle = Optional.empty();
    /** 더 물어볼 만한 내용. 없으면 빈 글자 */
    @Builder.Default
    private final String openDetail = "";
    /** 새로 꺼낼 화제나 생각을 보탤 부분. 없으면 빈 글자 */
    @Builder.Default
    private final String nextSubject = "";
    /** 화제가 바뀐 뒤의 말 수(바꾼 말 포함). 바뀌지 않았으면 0 */
    private final int activeTurns;
    private final boolean motiveDiscussed;
    private final boolean questionSkipped;
    /** 사람이 아닌 AI의 경험을 묻는 말인지 */
    private final boolean experienceAsked;
    @Builder.Default
    private final String toneGuidance = "";
    /** 기억을 더 찾아볼 질문 */
    @Builder.Default
    private final List<String> followUpQuestions = List.of();

    /** 분석하지 못했거나 분석이 필요 없는 말 */
    public static TurnAnalysis none() {
        return builder().build();
    }

    /** 분석에 보내는 부분: 최근 말 몇 개, 긴 말은 뒷부분만 */
    public static List<ChatMessage> analyzedPart(List<ChatMessage> messages) {
        return TurnVerifier.recentOf(messages);
    }

    /** AI의 답을 실제 대화와 맞춰 본다. messages의 마지막은 방금 회원이 한 말(가벼운 인사 제외)이어야 한다 */
    public static TurnAnalysis verified(AnalyzedTurn answer, List<ChatMessage> messages) {
        TurnVerifier verifier = new TurnVerifier(answer, messages);
        return verifier.verify();
    }

    /** 이전 화제를 답변에 넣지 말아야 하는지 */
    boolean isSubjectDropped() {
        return activeTurns > 0 || isCue(TurnCue.PIVOT) || isCue(TurnCue.DECLINE);
    }

    /** 농담을 원하지 않는 회원이면 농담 분위기를 뺀다. 힘든 기색은 남긴다 */
    TurnAnalysis withoutHumor() {
        if (turnStyle.equals(Optional.of(TurnStyle.SERIOUS))) {
            return this;
        }
        return toBuilder().turnStyle(Optional.empty()).toneGuidance("").build();
    }

    private boolean isCue(TurnCue cue) {
        return turnCue.equals(Optional.of(cue));
    }
}
