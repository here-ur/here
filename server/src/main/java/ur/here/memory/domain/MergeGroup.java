package ur.here.memory.domain;

import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 합칠 기억 묶음 하나와 합친 요약(평문). 임베딩은 저장 직전에 붙인다 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MergeGroup {

    /** 한 묶음에 넣을 수 있는 기억 수 */
    public static final int MIN_SIZE = 2;
    public static final int MAX_SIZE = 30;

    private final List<UUID> ids;
    private final String summary;
    private final float[] embedding;

    public static MergeGroup of(List<UUID> ids, String summary) {
        return new MergeGroup(List.copyOf(ids), summary, null);
    }

    /** 합친 요약의 임베딩을 붙인 새 묶음 */
    public MergeGroup withEmbedding(float[] embedding) {
        return new MergeGroup(ids, summary, embedding);
    }

    /** 기억 수와 합친 요약 길이가 규칙에 맞는지 */
    public boolean isValid() {
        boolean validSize = ids.size() >= MIN_SIZE && ids.size() <= MAX_SIZE;
        boolean validSummary = !summary.isBlank() && summary.length() <= ConversationMemory.MAX_SUMMARY_CHARS;
        return validSize && validSummary;
    }
}
