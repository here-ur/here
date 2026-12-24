package ur.here.member.infrastructure;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.member.domain.MemberProfile;
import ur.here.member.infrastructure.jpa.MemberProfileJpaRepository;
import ur.here.member.service.port.MemberProfileRepository;

/** 회원 프로필 포트 구현 */
@RequiredArgsConstructor
@Component
class MemberProfileRepositoryImpl implements MemberProfileRepository {

    private final MemberProfileJpaRepository memberProfileJpaRepository;

    @Override
    public Optional<MemberProfile> findByUserId(UUID userId) {
        return memberProfileJpaRepository.findById(userId);
    }

    @Override
    public MemberProfile save(MemberProfile memberProfile) {
        return memberProfileJpaRepository.save(memberProfile);
    }
}
