package ur.here.member.service.port;

import java.util.Optional;
import java.util.UUID;
import ur.here.member.domain.MemberProfile;

/**
 * 회원 프로필 저장소.
 */
public interface MemberProfileRepository {

    Optional<MemberProfile> findByUserId(UUID userId);

    MemberProfile save(MemberProfile memberProfile);
}
