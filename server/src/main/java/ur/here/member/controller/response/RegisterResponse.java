package ur.here.member.controller.response;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 가입 결과. false면 카카오·구글로 확인된 계정이 아니라 회원으로 만들지 않았다 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class RegisterResponse {

    private final boolean registered;

    public static RegisterResponse of(boolean registered) {
        return new RegisterResponse(registered);
    }
}
