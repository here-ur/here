package ur.here.chat.domain.context;

import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 답변 하나에 참고할 자료: 이번 말의 분석, 관련 기억, 지난 대화 요약, 대화 선호.
 * 개인 기록이라 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConversationContext {

    private static final ConversationContext EMPTY = new ConversationContext(TurnAnalysis.none(), List.of(), "",
            LearnedPreferences.empty());

    private final TurnAnalysis analysis;
    private final List<RelatedMemory> memories;
    private final String chatSummary;
    private final LearnedPreferences preferences;

    public static ConversationContext empty() {
        return EMPTY;
    }

    /** 끝났거나 거절한 화제는 기억과 요약으로 다시 꺼내지 않게 뺀다 */
    public static ConversationContext of(TurnAnalysis analysis, List<RelatedMemory> memories, String chatSummary,
            LearnedPreferences preferences) {
        boolean subjectDropped = analysis.isSubjectDropped();
        List<RelatedMemory> usableMemories = subjectDropped ? List.of() : List.copyOf(memories);
        String usableSummary = subjectDropped || analysis.isNewTopic() ? "" : chatSummary;
        TurnAnalysis usableAnalysis = isHumorOff(preferences) ? analysis.withoutHumor() : analysis;
        return new ConversationContext(usableAnalysis, usableMemories, usableSummary, preferences);
    }

    static boolean isHumorOff(LearnedPreferences preferences) {
        return preferences.find(PreferenceKey.HUMOR).equals(Optional.of(PreferenceValue.OFF));
    }
}
