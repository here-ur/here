package ur.here.memory.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.MemoryService;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.dto.ConsentStatusResult;
import ur.here.memory.domain.dto.MemoryListResult;
import ur.here.memory.domain.dto.MemoryResult;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.port.ConversationMemoryRepository;

/**
 * 회원이 보는 기억 조회. 제한 시간(5초)은 Next와 같다.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(MemoryProperties.class)
public class MemoryServiceImpl implements MemoryService {

    private static final int MAX_MEMORIES = 100;
    private static final int TIMEOUT_SECONDS = 5;

    private final ConversationMemoryRepository conversationMemoryRepository;
    private final FieldCipher fieldCipher;
    private final MemoryProperties memoryProperties;

    /** 대화 기억 동의가 없으면 지금 버전으로 받아야 한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public ConsentStatusResult findConsentStatus(UUID userId) {
        if (!memoryProperties.isEnabled()) {
            return ConsentStatusResult.notNeeded();
        }
        boolean consented = conversationMemoryRepository.existsConversationConsent(userId);
        String currentVersion = conversationMemoryRepository.findCurrentConsentVersion()
                .orElseThrow(() -> new BusinessException(ErrorCode.CONSENT_STATUS_UNAVAILABLE));
        return ConsentStatusResult.of(!consented, currentVersion);
    }

    /** 요약을 풀어 돌려준다. 하나라도 풀지 못하면 전체가 실패한다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public MemoryListResult findMemories(UUID userId) {
        if (!memoryProperties.isEnabled()) {
            return MemoryListResult.unavailable();
        }
        if (!fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
        boolean consented = conversationMemoryRepository.existsMemoryConsent(userId);
        List<ConversationMemory> latestMemories = conversationMemoryRepository.findLatestMemories(userId, MAX_MEMORIES);

        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        List<MemoryResult> memories = new ArrayList<>();
        for (ConversationMemory memory : latestMemories) {
            String summary = memoryCipher.decryptSummary(
                    SummaryTable.CONVERSATION_MEMORIES, memory.getSummary(), memory.getSummaryKeyVersion());
            MemoryResult result = MemoryResult.of(
                    memory.getId(), memory.getStatus(), memory.getCreatedAt(), memory.getUpdatedAt(), summary);
            memories.add(result);
        }
        return MemoryListResult.of(consented, memories);
    }
}
