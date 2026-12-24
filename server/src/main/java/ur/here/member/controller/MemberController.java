package ur.here.member.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.security.AuthenticatedAccount;
import ur.here.common.security.AuthenticatedMember;
import ur.here.member.controller.port.MemberAccountService;
import ur.here.member.controller.response.MemberStatusResponse;
import ur.here.member.controller.response.RegisterResponse;
import ur.here.member.domain.dto.BasicsRequest;
import ur.here.member.domain.dto.DisplayNameRequest;
import ur.here.member.domain.dto.MemberStatusResult;

/**
 * 회원 API: 가입 확인, 가입, 탈퇴와 취소, 회원 정보.
 * 가입 확인·가입·탈퇴·취소는 회원이 아니거나 탈퇴한 사람도 부르므로 AuthenticatedAccount를 받는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/member")
public class MemberController {

    private final MemberAccountService memberAccountService;

    /** 회원인지, 탈퇴를 신청했는지, 성별·생년월일을 물어야 하는지. 앱에 들어올 때 확인한다 */
    @GetMapping
    public ResponseEntity<MemberStatusResponse> getStatus(AuthenticatedAccount account) {
        try {
            MemberStatusResult result = memberAccountService.findStatus(account.getUserId());
            MemberStatusResponse response = MemberStatusResponse.from(result);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.ACCOUNT_CHECK_FAILED);
        }
    }

    /** 카카오·구글로 로그인한 계정을 회원으로 만든다 */
    @PostMapping
    public ResponseEntity<RegisterResponse> register(AuthenticatedAccount account) {
        try {
            boolean registered = memberAccountService.register(account.getUserId());
            RegisterResponse response = RegisterResponse.of(registered);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.REGISTER_FAILED);
        }
    }

    /** 탈퇴를 신청한다. 7일 안에는 취소할 수 있다 */
    @DeleteMapping
    public ResponseEntity<Void> withdraw(AuthenticatedAccount account) {
        try {
            memberAccountService.withdraw(account.getUserId());
            return noContent();
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.WITHDRAW_FAILED);
        }
    }

    /** 탈퇴 신청을 취소한다 */
    @DeleteMapping("/withdrawal")
    public ResponseEntity<Void> cancelWithdrawal(AuthenticatedAccount account) {
        try {
            memberAccountService.cancelWithdrawal(account.getUserId());
            return noContent();
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.WITHDRAWAL_CANCEL_FAILED);
        }
    }

    /** 성별·생년월일을 저장한다 */
    @PutMapping("/basics")
    public ResponseEntity<Void> saveBasics(AuthenticatedMember member, @Valid @RequestBody BasicsRequest basicsRequest) {
        try {
            memberAccountService.saveBasics(member.getUserId(), basicsRequest);
            return noContent();
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.BASICS_SAVE_FAILED);
        }
    }

    /** 친구 목록에 보이는 이름을 바꾼다. 빈 이름이면 지운다 */
    @PutMapping("/display-name")
    public ResponseEntity<Void> changeDisplayName(AuthenticatedMember member,
            @Valid @RequestBody DisplayNameRequest displayNameRequest) {
        String displayName = displayNameRequest.getName();
        try {
            memberAccountService.changeDisplayName(member.getUserId(), displayName);
            return noContent();
        } catch (RuntimeException e) {
            throw BusinessException.orElse(e, ErrorCode.DISPLAY_NAME_SAVE_FAILED);
        }
    }

    private static ResponseEntity<Void> noContent() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
