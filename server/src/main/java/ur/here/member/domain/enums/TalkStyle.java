package ur.here.member.domain.enums;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 캐릭터 만나기에서 고른 대화 방식 */
@Getter
@RequiredArgsConstructor
public enum TalkStyle {

    LISTEN("listen"),
    SORT("sort"),
    CHAT("chat");

    /** 프로필에 저장하는 값 */
    private final String code;

    public static Optional<TalkStyle> find(String code) {
        return Arrays.stream(values())
                .filter(talkStyle -> talkStyle.code.equals(code))
                .findFirst();
    }
}
