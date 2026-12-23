package ur.here.memory.infrastructure;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.memory.domain.ConversationPreference;
import ur.here.memory.infrastructure.jpa.ConversationPreferenceJpaRepository;
import ur.here.memory.service.port.ConversationPreferenceRepository;

/**
 * 대화에서 배운 선호 저장소 구현.
 */
@Component
@RequiredArgsConstructor
class ConversationPreferenceRepositoryImpl implements ConversationPreferenceRepository {

    private final ConversationPreferenceJpaRepository conversationPreferenceJpaRepository;

    /** 회원의 선호 근거 */
    @Override
    public List<ConversationPreference> findPreferences(UUID userId) {
        return conversationPreferenceJpaRepository.findByUserId(userId);
    }

    /** 선호 근거 저장 */
    @Override
    public void savePreferences(List<ConversationPreference> preferences) {
        conversationPreferenceJpaRepository.saveAll(preferences);
    }

    /** 선호 근거 삭제 */
    @Override
    public void deletePreferences(List<ConversationPreference> preferences) {
        conversationPreferenceJpaRepository.deleteAll(preferences);
    }

    /** 회원의 선호 전부 삭제 */
    @Override
    public void deleteAllPreferences(UUID userId) {
        conversationPreferenceJpaRepository.deleteAllByUserId(userId);
    }
}
