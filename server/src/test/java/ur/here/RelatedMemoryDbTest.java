package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.common.ai.FakeAiReplies;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.domain.dto.MemoryResult;

/**
 * 지금 하는 말과 관련 있는 기억 찾기(예전 DB 함수 match_memories). 글·음성 대화가 쓴다.
 */
class RelatedMemoryDbTest extends MemoryApiDbTest {

    private static final float[] EMBEDDING = FakeAiReplies.vector(1, 0);

    @Autowired
    private MemoryService memoryService;

    @Test
    void 관련_있는_기억만_가까운_것부터_다섯_개까지_찾는다() {
        // given: 뜻이 다른 기억 하나와, 비슷한 기억 여섯
        insertConsent(userId, CONSENT_VERSION);
        saveMemory(userId, "관련 없음", FakeAiReplies.vector(0, 1));
        for (int i = 1; i <= 6; i++) {
            saveMemory(userId, "비슷한 기억 " + i, FakeAiReplies.vector(1, i * 0.1f));
        }

        // when
        List<MemoryResult> relatedMemories = memoryService.findRelatedMemories(userId, EMBEDDING);

        // then
        assertThat(relatedMemories).extracting(MemoryResult::getSummary)
                .containsExactly("비슷한 기억 1", "비슷한 기억 2", "비슷한 기억 3", "비슷한 기억 4", "비슷한 기억 5");
    }

    @Test
    void 다른_회원의_기억은_찾지_않는다() {
        // given
        insertConsent(userId, CONSENT_VERSION);
        saveMemory(otherUserId, "다른 회원의 기억", EMBEDDING);

        // when
        List<MemoryResult> relatedMemories = memoryService.findRelatedMemories(userId, EMBEDDING);

        // then
        assertThat(relatedMemories).isEmpty();
    }

    @Test
    void 기억_동의가_없으면_기억을_찾지_않는다() {
        // given
        saveMemory(userId, "산책을 좋아한다", EMBEDDING);

        // when
        List<MemoryResult> relatedMemories = memoryService.findRelatedMemories(userId, EMBEDDING);

        // then
        assertThat(relatedMemories).isEmpty();
    }

    private void saveMemory(UUID owner, String summary, float[] embedding) {
        UUID memoryId = insertReadyMemory(owner, summary, NOW);
        String vector = Arrays.toString(embedding);
        ADMIN.sql("update public.conversation_memories set embedding = cast(:e as extensions.vector) where id = :id")
                .param("e", vector).param("id", memoryId).update();
    }
}
