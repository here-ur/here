package ur.here.memory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.crypto.FieldCipher;
import ur.here.memory.controller.port.MemoryOrganizeService;
import ur.here.memory.domain.ChatContextState;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.ConversationMessage;
import ur.here.memory.domain.MemoryOrganizePlan;
import ur.here.memory.domain.MemoryOrganizeRun;
import ur.here.memory.domain.MergeGroup;
import ur.here.memory.domain.dto.MemoryOrganizeJobResult;
import ur.here.memory.domain.dto.SummaryMessage;
import ur.here.memory.domain.enums.MemoryStatus;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.MemoryOrganizeRepository;

/**
 * 기억 정리의 DB 단계. 예전 DB 함수 issue_context_work, claim_context_work, finish_context_work와 같은 규칙이다.
 * 회원 단위 잠금을 먼저 잡아 같은 회원의 기억 작업(요약, 삭제, 동의 변경 등)과 겹치지 않게 한다.
 */
@Service
@RequiredArgsConstructor
public class MemoryOrganizeServiceImpl implements MemoryOrganizeService {

    /** 한 번에 다시 보는 기억(오늘 안 본 것) 수 */
    static final int SEED_MEMORIES = 10;
    /** 다시 보는 기억마다 함께 보여 줄 가장 비슷한 기억 수 */
    static final int NEIGHBOR_MEMORIES = 2;
    /** 한 번에 대화 요약에 반영하는 대화 묶음 수 */
    static final int BATCHES_PER_RUN = 2;

    private final MemoryOrganizeRepository memoryOrganizeRepository;
    private final ConversationMemoryRepository conversationMemoryRepository;
    private final FieldCipher fieldCipher;
    private final Clock clock;

    /** 오래된 작업 기록 삭제 */
    @Override
    @Transactional
    public int deleteOldRuns() {
        Instant now = clock.instant();
        Instant cutoff = MemoryOrganizeRun.expiredBefore(now);
        return memoryOrganizeRepository.deleteRunsCreatedBefore(cutoff);
    }

    /** 지금 정리할 회원 */
    @Override
    @Transactional(readOnly = true)
    public List<UUID> findDueMembers(int limit) {
        Instant now = clock.instant();
        Instant dayStart = MemoryOrganizeRun.dayStart(now);
        Instant keptAfter = ConversationMessage.keptAfter(now);
        List<UUID> memberIdList = memoryOrganizeRepository.findMembersWithWork(dayStart, keptAfter);

        // 진행 중인 정리와 오늘 실패 횟수는 작업 기록으로 판단한다(회원별로 묶음)
        Instant since = earlier(dayStart, now.minus(MemoryOrganizeRun.LEASE));
        List<MemoryOrganizeRun> runs = memoryOrganizeRepository.findRunsSince(memberIdList, since);
        Map<UUID, List<MemoryOrganizeRun>> runsByMember = new HashMap<>();
        for (MemoryOrganizeRun run : runs) {
            runsByMember.computeIfAbsent(run.getUserId(), id -> new ArrayList<>()).add(run);
        }

        List<UUID> dueMemberIdList = new ArrayList<>();
        for (UUID memberId : memberIdList) {
            if (dueMemberIdList.size() >= limit) {
                break;
            }
            List<MemoryOrganizeRun> memberRuns = runsByMember.getOrDefault(memberId, List.of());
            if (isDue(memberRuns, dayStart, now)) {
                dueMemberIdList.add(memberId);
            }
        }
        return dueMemberIdList;
    }

    /** 회원 한 명의 새벽 정리를 시작한다: 동의·차례를 다시 확인하고, 재료(기억, 대화, 대화 요약)를 읽고, 작업 기록을 남긴다 */
    @Override
    @Transactional
    public Optional<MemoryOrganizeJobResult> claim(UUID userId) {
        // 같은 회원의 기억 작업과 겹치지 않게 회원 단위로 잠근다
        conversationMemoryRepository.lockMember(userId);
        if (!conversationMemoryRepository.existsConversationConsent(userId)) {
            return Optional.empty();
        }
        // 그새 다른 곳이 시작했거나 오늘 실패가 다 찼으면 그만둔다
        Instant now = clock.instant();
        Instant dayStart = MemoryOrganizeRun.dayStart(now);
        Instant since = earlier(dayStart, now.minus(MemoryOrganizeRun.LEASE));
        List<MemoryOrganizeRun> runs = memoryOrganizeRepository.findRunsSince(List.of(userId), since);
        if (!isDue(runs, dayStart, now)) {
            return Optional.empty();
        }

        // 대화 요약(없으면 빈 행을 만듦)과 지금 버전
        memoryOrganizeRepository.createStateIfMissing(userId);
        ChatContextState state = memoryOrganizeRepository.findState(userId).orElseThrow();

        // AI에 보낼 재료: 오늘 안 본 기억 + 각각 가장 비슷한 기억, 대화 요약에 반영 안 된 대화 묶음 2개의 원문
        List<ConversationMemory> memories = memoryOrganizeRepository.findMemoriesToReview(userId, dayStart, SEED_MEMORIES,
                NEIGHBOR_MEMORIES);
        Instant keptAfter = ConversationMessage.keptAfter(now);
        List<UUID> batchIds = memoryOrganizeRepository.findUnreflectedBatches(userId, keptAfter, BATCHES_PER_RUN);
        List<ConversationMessage> messages = memoryOrganizeRepository.findMessagesOfBatches(userId, batchIds, keptAfter);

        // 작업 기록: 진행 중(2분), 시작할 때 본 대화 요약 버전
        MemoryOrganizeRun run = MemoryOrganizeRun.startNightly(userId, state.getRevision(), batchIds, now);
        memoryOrganizeRepository.saveRun(run);

        List<SummaryMessage> jobMessages = new ArrayList<>();
        for (ConversationMessage message : messages) {
            jobMessages.add(SummaryMessage.from(message));
        }
        MemoryOrganizeJobResult jobResult = MemoryOrganizeJobResult.of(run.getId(), userId, state.getRevision(), memories, jobMessages, batchIds,
                state.getSummary(), state.getSummaryKeyVersion());
        return Optional.of(jobResult);
    }

    /** 정리 계획을 저장한다. 시작한 뒤 바뀐 게 하나라도 있으면 통째로 버린다 */
    @Override
    @Transactional
    public boolean complete(MemoryOrganizeJobResult jobResult, MemoryOrganizePlan plan, String summaryModel, String promptVersion) {
        UUID userId = jobResult.getUserId();
        conversationMemoryRepository.lockMember(userId);
        if (!conversationMemoryRepository.existsConversationConsent(userId)) {
            return false;
        }
        // 처리 제한 시간(2분) 안이고 아직 끝나지 않았는지
        Instant now = clock.instant();
        Optional<MemoryOrganizeRun> optionalRun = memoryOrganizeRepository.findRun(jobResult.getRunId());
        boolean canComplete = optionalRun.isPresent() && optionalRun.get().canComplete(now);
        if (!canComplete) {
            return false;
        }
        // 그사이 대화 요약이 다시 쓰였으면(대화 직후 정리 등) 버린다
        ChatContextState state = memoryOrganizeRepository.findState(userId).orElseThrow();
        if (state.getRevision() != jobResult.getRevision()) {
            return false;
        }
        // 보여 준 기억이 그사이 고쳐지거나 지워졌으면 버린다
        if (!memoriesUnchanged(jobResult)) {
            return false;
        }
        // 반영할 대화 묶음이 그사이 지워졌으면(30일 정리) 버린다
        int remainingBatches = memoryOrganizeRepository.countBatches(userId, jobResult.getBatchIds());
        if (remainingBatches != jobResult.getBatchIds().size()) {
            return false;
        }

        MemoryCipher cipher = MemoryCipher.of(fieldCipher, userId);
        // 합치기: 가장 먼저 만든 기억에 합친 요약을 쓰고, 나머지는 삭제 상태로(어디로 갔는지 이력 남김)
        for (MergeGroup group : plan.getGroups()) {
            UUID targetMemoryId = jobResult.mergeTargetOf(group.getIds());
            List<UUID> sourceMemoryIdList = new ArrayList<>(group.getIds());
            sourceMemoryIdList.remove(targetMemoryId);
            EncryptedField encryptedSummary = cipher.encryptSummary(SummaryTable.CONVERSATION_MEMORIES, group.getSummary());
            memoryOrganizeRepository.addMergeSources(sourceMemoryIdList, targetMemoryId);
            memoryOrganizeRepository.writeMergedSummary(userId, targetMemoryId, encryptedSummary.getValue(), encryptedSummary.getKeyVersion(),
                    group.getEmbedding(), summaryModel, promptVersion, now);
            memoryOrganizeRepository.markDeleted(userId, sourceMemoryIdList, now);
        }
        // 버리기: 새 정보가 없는 기억은 삭제 상태로
        memoryOrganizeRepository.markDeleted(userId, plan.getDiscards(), now);
        // 보여 준 기억은 오늘 본 것으로 표시(오늘 새벽 정리에서 다시 보지 않게)
        memoryOrganizeRepository.markReviewed(userId, jobResult.shownIds(), true, now);

        // 대화 요약을 다시 쓰고(버전 +1), 반영한 묶음을 남긴다
        EncryptedField encryptedChatSummary = cipher.encryptSummary(SummaryTable.CHAT_CONTEXT_STATE, plan.getChatSummary());
        state.rewrite(encryptedChatSummary.getValue(), encryptedChatSummary.getKeyVersion(), now);
        memoryOrganizeRepository.addContextSources(userId, jobResult.getBatchIds());

        optionalRun.get().complete(now);
        return true;
    }

    /** 정리하지 못했다 */
    @Override
    @Transactional
    public void fail(MemoryOrganizeJobResult jobResult) {
        conversationMemoryRepository.lockMember(jobResult.getUserId());
        Instant now = clock.instant();
        Optional<MemoryOrganizeRun> optionalRun = memoryOrganizeRepository.findRun(jobResult.getRunId());
        optionalRun.ifPresent(run -> run.fail(now));
    }

    /** 진행 중인 정리가 없고 오늘 실패가 3번 미만이면 정리할 차례다 */
    private static boolean isDue(List<MemoryOrganizeRun> runs, Instant dayStart, Instant now) {
        int failures = 0;
        for (MemoryOrganizeRun run : runs) {
            if (run.isActive(now)) {
                return false;
            }
            if (run.isNightlyFailureSince(dayStart, now)) {
                failures++;
            }
        }
        return failures < MemoryOrganizeRun.DAILY_FAILURE_LIMIT;
    }

    /** 보여 준 기억이 모두 아직 완료 상태이고, 마지막 변경 시각이 시작할 때와 같은지 */
    private boolean memoriesUnchanged(MemoryOrganizeJobResult jobResult) {
        List<ConversationMemory> currentMemoryList = memoryOrganizeRepository.findMemories(jobResult.getUserId(), jobResult.shownIds());
        if (currentMemoryList.size() != jobResult.getMemories().size()) {
            return false;
        }
        for (ConversationMemory memory : currentMemoryList) {
            Instant seenUpdatedAt = jobResult.updatedAtOf(memory.getId());
            boolean unchanged = memory.getStatus() == MemoryStatus.READY && memory.getUpdatedAt().equals(seenUpdatedAt);
            if (!unchanged) {
                return false;
            }
        }
        return true;
    }

    private static Instant earlier(Instant a, Instant b) {
        if (a.isBefore(b)) {
            return a;
        }
        return b;
    }
}
