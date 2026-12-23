package ur.here.memory.service;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.crypto.FieldCipher;
import ur.here.memory.controller.port.ChatSummaryService;
import ur.here.memory.domain.ChatContextState;
import ur.here.memory.domain.enums.SummaryTable;
import ur.here.memory.service.port.ConversationMemoryRepository;
import ur.here.memory.service.port.MemoryOrganizeRepository;

/**
 * 누적 대화 요약 조회(예전 DB 함수 context_access_revision, read_chat_summary와 같은 규칙).
 */
@Service
@RequiredArgsConstructor
public class ChatSummaryServiceImpl implements ChatSummaryService {

    private static final int TIMEOUT_SECONDS = 5;

    private final ConversationMemoryRepository conversationMemoryRepository;
    private final MemoryOrganizeRepository memoryOrganizeRepository;
    private final FieldCipher fieldCipher;

    /** 요약을 아직 만들지 않은 회원은 0 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public Optional<Long> findRevision(UUID userId) {
        if (!conversationMemoryRepository.existsConversationConsent(userId)) {
            return Optional.empty();
        }
        Optional<ChatContextState> state = memoryOrganizeRepository.findState(userId);
        long revision = state.map(ChatContextState::getRevision).orElse(0L);
        return Optional.of(revision);
    }

    /** 너무 긴 요약은 쓰지 않는다 */
    @Override
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    public String findChatSummary(UUID userId) {
        if (!conversationMemoryRepository.existsConversationConsent(userId)) {
            return "";
        }
        Optional<ChatContextState> foundState = memoryOrganizeRepository.findState(userId);
        if (foundState.isEmpty()) {
            return "";
        }
        ChatContextState state = foundState.get();
        MemoryCipher memoryCipher = MemoryCipher.of(fieldCipher, userId);
        String summary = memoryCipher.decryptSummary(SummaryTable.CHAT_CONTEXT_STATE, state.getSummary(),
                state.getSummaryKeyVersion());
        return summary.length() <= ChatContextState.MAX_SUMMARY_CHARS ? summary : "";
    }
}
