package ur.here.chat.domain.reply;

import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.chat.domain.search.WebSource;

/**
 * 고양이의 답. 대화 내용이 있어 toString을 만들지 않는다.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ReplyResult {

    private final String text;
    /** 회원의 말에 위기 표현이 있었는지 */
    private final boolean crisis;
    /** 검색에서 확인한 출처. 음성은 답에 적는 대신 화면에 보여 준다 */
    private final List<WebSource> sources;

    public static ReplyResult of(String text, boolean crisis, List<WebSource> sources) {
        return new ReplyResult(text, crisis, List.copyOf(sources));
    }
}
