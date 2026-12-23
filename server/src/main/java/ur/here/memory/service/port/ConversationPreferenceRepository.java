package ur.here.memory.service.port;

import java.util.List;
import java.util.UUID;
import ur.here.memory.domain.ConversationPreference;

/**
 * 대화에서 배운 선호 저장소 포트.
 */
public interface ConversationPreferenceRepository {

    /** 회원의 선호 근거 전부 */
    List<ConversationPreference> findPreferences(UUID userId);

    /** 새 행을 넣거나 바뀐 값을 저장한다 */
    void savePreferences(List<ConversationPreference> preferences);

    void deletePreferences(List<ConversationPreference> preferences);

    /** 회원의 선호를 모두 지운다 */
    void deleteAllPreferences(UUID userId);
}
