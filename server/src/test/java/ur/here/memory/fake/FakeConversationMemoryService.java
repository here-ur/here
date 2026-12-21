package ur.here.memory.fake;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ur.here.memory.controller.port.ConversationMemoryService;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.domain.dto.SummaryJobResult;

/**
 * 요약할 묶음이 없는 기억 서비스. 불린 단계를 순서대로 기록한다.
 */
public class FakeConversationMemoryService implements ConversationMemoryService {

    private final List<String> calls = new ArrayList<>();

    @Override
    public int failStuck() {
        calls.add("failStuck");
        return 0;
    }

    @Override
    public List<CandidateBatchResult> findCandidateBatches(int limit) {
        calls.add("findCandidateBatches");
        return List.of();
    }

    @Override
    public Optional<SummaryJobResult> claim(UUID userId, UUID batchId) {
        calls.add("claim");
        return Optional.empty();
    }

    @Override
    public boolean complete(SummaryJobResult job, String summary, float[] embedding, String summaryModel, String promptVersion) {
        calls.add("complete");
        return false;
    }

    @Override
    public void fail(SummaryJobResult job) {
        calls.add("fail");
    }

    public List<String> calls() {
        return List.copyOf(calls);
    }
}
