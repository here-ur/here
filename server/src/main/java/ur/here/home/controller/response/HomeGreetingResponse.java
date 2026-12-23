package ur.here.home.controller.response;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 홈 인사말 응답. 인사말이 없으면 null을 보내고, 앱은 인사말을 띄우지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class HomeGreetingResponse {

    private final String headline;

    public static HomeGreetingResponse of(Optional<String> headline) {
        return new HomeGreetingResponse(headline.orElse(null));
    }
}
