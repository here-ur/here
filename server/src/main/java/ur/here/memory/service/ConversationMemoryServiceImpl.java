package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.FieldCipher;
import ur.here.memory.controller.port.ConversationMemoryService;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.dto.CandidateBatchResult;
import ur.here.memory.domain.dto.SummaryJobResult;
import ur.here.memory.domain.dto.SummaryMessage;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.ConversationRepository;

/**
 * 대화 요약 작업의 DB 단계. 예전 DB 함수 issue_conversation_work, claim_conversation_batch, finish_memory, fail_memory와 같은 규칙이다.
 * 회원 단위 잠금을 먼저 잡아 같은 회원의 기억 작업이 겹치지 않게 한다.
 */
@Service
@RequiredArgsConstructor
public class ConversationMemoryServiceImpl implements ConversationMemoryService {

    /** 요약할 묶음 앞에서 맥락으로 함께 보내는 원문 수 */
    static final int CONTEXT_MESSAGES = 2;

    private final ConversationMemoryRepository conversationMemoryRepository;
    private final ConversationRepository conversationRepository;
    private final FieldCipher fieldCipher;
    private final Clock clock;

    /** 시도를 다 쓰고 멈춘 처리 중 행을 실패로 */
    @Override
    @Transactional
    public int failStuck() {
        // 서버가 요약 도중 꺼져 "처리 중"으로 멈춘 마지막(5번째) 시도는 더 시도하지 않고 실패로 끝낸다
        Instant now = clock.instant();
        Instant leaseEnded = ConversationMemory.leaseEndedAtOrBefore(now);
        return conversationMemoryRepository.failStuck(ConversationMemory.MAX_ATTEMPTS, leaseEnded);
    }

    /** 요약 후보 */
    @Override
    @Transactional(readOnly = true)
    public List<CandidateBatchResult> findCandidateBatches(int limit) {
        Instant now = clock.instant();
        Instant keptAfter = ConversationMessage.keptAfter(now);
        return conversationMemoryRepository.findCandidateBatches(ConversationMemory.MAX_ATTEMPTS, keptAfter, limit);
    }

    /** 묶음 하나의 요약을 시작한다: 동의·원문·차례를 다시 확인하고, 기억 행을 새로 만들거나 다시 시도로 바꾼 뒤 원문(암호문)을 돌려준다 */
    @Override
    @Transactional
    public Optional<SummaryJobResult> claim(UUID userId, UUID batchId) {
        // 같은 회원의 기억 작업(삭제·동의 변경 등)과 겹치지 않게 회원 단위로 잠근다
        conversationMemoryRepository.lockMember(userId);
        // 동의가 없거나 탈퇴했으면 시작하지 않는다
        if (!conversationMemoryRepository.existsConversationConsent(userId)) {
            return Optional.empty();
        }

        // 이 묶음의 기억 행을 잠그고, 다시 시작할 때가 아니면 그만둔다(후보 쿼리는 이걸 거르지 않음)
        Instant now = clock.instant();
        String sourceKey = ConversationMemory.sourceKeyOfBatch(batchId);
        Optional<ConversationMemory> existing = conversationMemoryRepository.findWithLockBySourceKey(userId, sourceKey);
        if (existing.isPresent() && !existing.get().isRetryDue(now)) {
            return Optional.empty();
        }

        // AI에 보낼 재료: 요약할 이 묶음의 원문(30일 안)과, 맥락용으로 바로 앞 다른 묶음의 2줄
        Instant keptAfter = ConversationMessage.keptAfter(now);
        List<ConversationMessage> messages = conversationRepository.findBatchMessages(userId, batchId, keptAfter);
        if (messages.isEmpty()) {
            return Optional.empty();
        }
        List<ConversationMessage> context = conversationRepository.findMessagesBefore(userId, batchId, keptAfter, CONTEXT_MESSAGES);

        // "처리 중"으로 표시하고 작업 번호를 받는다(처음이면 행을 새로 만들고, 아니면 다시 시도로 바꿈)
        ConversationMemory memory;
        if (existing.isPresent()) {
            memory = existing.get();
            memory.retry(now);
        } else {
            ConversationMemory started = ConversationMemory.startForBatch(userId, batchId, now);
            memory = conversationMemoryRepository.save(started);
        }

        // 원문은 암호문 그대로 넘긴다(푸는 건 AI에 보내기 직전, 트랜잭션 밖에서)
        List<SummaryMessage> jobMessages = toSummaryMessages(messages);
        List<SummaryMessage> jobContext = toSummaryMessages(context);
        SummaryJobResult job = SummaryJobResult.of(memory.getId(), userId, memory.getLease(), jobMessages, jobContext);
        return Optional.of(job);
    }

    /** 요약을 암호화해 임베딩과 함께 저장한다. 저장 직전에 동의와 작업 번호를 다시 확인한다 */
    @Override
    @Transactional
    public boolean complete(SummaryJobResult job, String summary, float[] embedding, String summaryModel, String promptVersion) {
        // 시작할 때와 같은 회원 잠금
        conversationMemoryRepository.lockMember(job.getUserId());
        // AI를 기다리는 동안 동의를 철회했으면 버린다
        if (!conversationMemoryRepository.existsConversationConsent(job.getUserId())) {
            return false;
        }
        // 작업 번호가 다르거나(그새 다른 곳이 다시 시작) 2분이 지났으면 버린다
        Optional<ConversationMemory> found = conversationMemoryRepository.findWithLockById(job.getMemoryId());
        Instant now = clock.instant();
        boolean canComplete = found.isPresent() && found.get().canComplete(job.getLease(), now);
        if (!canComplete) {
            return false;
        }
        // 요약은 회원 키로 암호화해서 임베딩과 함께 쿼리 하나로 저장한다
        MemoryCipher cipher = MemoryCipher.of(fieldCipher, job.getUserId());
        EncryptedField encrypted = cipher.encryptSummary(SummaryTable.CONVERSATION_MEMORIES, summary);
        conversationMemoryRepository.complete(job.getMemoryId(), encrypted.getValue(), encrypted.getKeyVersion(), embedding,
                summaryModel, promptVersion, now);
        return true;
    }

    /** 요약하지 못했다(작업 번호가 맞을 때만 실패로 남김) */
    @Override
    @Transactional
    public void fail(SummaryJobResult job) {
        conversationMemoryRepository.lockMember(job.getUserId());
        Optional<ConversationMemory> found = conversationMemoryRepository.findWithLockById(job.getMemoryId());
        Instant now = clock.instant();
        // 실패로 바꾸면 1분·5분·30분·2시간 뒤 다시 후보가 된다. 작업 번호가 다르면 엔티티가 그대로 둔다
        found.ifPresent(memory -> memory.fail(job.getLease(), now));
    }

    /** 원문 행을 작업에 담을 모양(암호문 그대로)으로 */
    private static List<SummaryMessage> toSummaryMessages(List<ConversationMessage> messages) {
        List<SummaryMessage> result = new ArrayList<>();
        for (ConversationMessage message : messages) {
            String role = message.getRole().name().toLowerCase();
            result.add(SummaryMessage.of(role, message.getContent(), message.getContentKeyVersion()));
        }
        return result;
    }
}
