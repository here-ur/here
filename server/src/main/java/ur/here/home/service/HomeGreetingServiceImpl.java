package ur.here.home.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.home.controller.port.HomeGreetingService;
import ur.here.home.domain.GreetingCandidates;
import ur.here.home.domain.GreetingDay;
import ur.here.home.domain.dto.GreetingMemory;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.domain.dto.MemoryResult;

/**
 * 홈에서 먼저 건네는 인사말: 기억 읽기 → 소재 고르기(AI) → 그사이 동의나 기억이 바뀌었는지 확인.
 * AI 호출 중에 DB 커넥션을 점유하지 않게 트랜잭션 밖에서 호출한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeGreetingServiceImpl implements HomeGreetingService {

    private static final int MAX_MEMORIES = 20;

    private final MemoryService memoryService;
    private final HomeTopicPicker homeTopicPicker;
    private final MemoryConsentGate memoryConsentGate;
    private final FieldCipher fieldCipher;
    private final Clock clock;

    @Override
    public Optional<String> findHeadline(UUID userId) {
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
        GreetingDay today = GreetingDay.of(userId, clock.instant());
        if (!today.isMemoryDay()) {
            return Optional.empty();
        }
        List<MemoryResult> memories = findMemories(userId);
        if (memories.isEmpty()) {
            return Optional.empty();
        }
        GreetingCandidates candidates = candidatesOf(memories);
        Optional<String> headline = homeTopicPicker.pick(userId, candidates, today);

        // AI가 고르는 동안 동의를 철회했거나 기억을 지웠으면 쓰지 않는다
        memoryConsentGate.requireConsent(userId);
        List<MemoryResult> currentMemories = findMemories(userId);
        boolean unchanged = memories.equals(currentMemories);
        return unchanged ? headline : Optional.empty();
    }

    /** 읽지 못하면 기억이 없는 것으로 보고 인사말 없이 넘어간다 */
    private List<MemoryResult> findMemories(UUID userId) {
        try {
            return memoryService.findLatestReadyMemories(userId, MAX_MEMORIES);
        } catch (DataAccessException | TransactionException e) {
            log.warn("[홈 인사] 기억을 읽지 못함 cause={}", BusinessException.causeOf(e));
            return List.of();
        } catch (RuntimeException e) {
            log.error("[홈 인사] 기억 복호화 실패 cause={}", BusinessException.causeOf(e));
            return List.of();
        }
    }

    private static GreetingCandidates candidatesOf(List<MemoryResult> memories) {
        List<GreetingMemory> greetingMemories = new ArrayList<>();
        for (MemoryResult memory : memories) {
            GreetingMemory greetingMemory = GreetingMemory.of(memory.getId(), memory.getSummary(), memory.getUpdatedAt());
            greetingMemories.add(greetingMemory);
        }
        return GreetingCandidates.from(greetingMemories);
    }
}
