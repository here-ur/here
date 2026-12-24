package ur.here.member.service;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.member.controller.port.MemberProfileService;
import ur.here.member.domain.MemberProfile;
import ur.here.member.domain.dto.ProfileRequest;
import ur.here.member.service.port.MemberProfileRepository;

/**
 * 프로필 읽기·저장·초기화. 예전에는 앱이 로그인 계정 정보에 직접 저장했다.
 */
@Service
@RequiredArgsConstructor
public class MemberProfileServiceImpl implements MemberProfileService {

    private final MemberProfileRepository memberProfileRepository;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Optional<MemberProfile> findProfile(UUID userId) {
        return memberProfileRepository.findByUserId(userId);
    }

    @Override
    @Transactional
    public void saveProfile(UUID userId, ProfileRequest profileRequest) {
        MemberProfile profile = findOrCreate(userId);
        profile.change(profileRequest, clock.instant());
        memberProfileRepository.save(profile);
    }

    @Override
    @Transactional
    public void resetProfile(UUID userId) {
        MemberProfile profile = findOrCreate(userId);
        profile.reset(clock.instant());
        memberProfileRepository.save(profile);
    }

    private MemberProfile findOrCreate(UUID userId) {
        return memberProfileRepository.findByUserId(userId)
                .orElseGet(() -> MemberProfile.emptyOf(userId));
    }
}
