package ur.here.member.controller.port;

import java.util.Optional;
import java.util.UUID;
import ur.here.member.domain.MemberProfile;
import ur.here.member.domain.dto.ProfileRequest;

/**
 * 캐릭터 만나기와 꾸미기에서 정한 프로필.
 */
public interface MemberProfileService {

    /** 저장한 프로필. 한 번도 저장하지 않았으면 비어 있다 */
    Optional<MemberProfile> findProfile(UUID userId);

    void saveProfile(UUID userId, ProfileRequest profileRequest);

    /** 처음부터 다시 만들 수 있게 지운다 */
    void resetProfile(UUID userId);
}
