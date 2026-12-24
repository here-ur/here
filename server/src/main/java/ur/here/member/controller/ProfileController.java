package ur.here.member.controller;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedMember;
import ur.here.member.controller.port.MemberProfileService;
import ur.here.member.controller.response.ProfileResponse;
import ur.here.member.domain.MemberProfile;
import ur.here.member.domain.dto.ProfileRequest;

/**
 * 프로필 API: 캐릭터 이름·꾸미기, 내 이름, 대화 방식, 캐릭터 만나기의 답.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final MemberProfileService memberProfileService;

    @GetMapping
    public ProfileResponse getProfile(AuthenticatedMember member) {
        try {
            Optional<MemberProfile> optionalProfile = memberProfileService.findProfile(member.getUserId());
            ProfileResponse response = ProfileResponse.of(optionalProfile);
            return response;
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.PROFILE_UNAVAILABLE);
        }
    }

    /** 프로필 전체를 바꾼다. 보내지 않은 값은 지워진다 */
    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveProfile(AuthenticatedMember member, @RequestBody ProfileRequest profileRequest) {
        try {
            memberProfileService.saveProfile(member.getUserId(), profileRequest);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.PROFILE_SAVE_FAILED);
        }
    }

    /** 캐릭터 만나기를 처음부터 다시 하도록 지운다 */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetProfile(AuthenticatedMember member) {
        try {
            memberProfileService.resetProfile(member.getUserId());
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.PROFILE_SAVE_FAILED);
        }
    }
}
