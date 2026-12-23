package ur.here.memory.controller.port;

import java.util.Optional;
import java.util.UUID;

/**
 * 답변에 참고하는 누적 대화 요약과, 읽는 동안 기억이 바뀌었는지 알아보는 버전.
 */
public interface ChatSummaryService {

    /** 회원 기억의 지금 버전. 기억을 지우거나 요약이 바뀌면 달라진다. 대화 저장 동의가 없으면 비어 있다 */
    Optional<Long> findRevision(UUID userId);

    /** 누적 대화 요약. 동의가 없거나 요약이 없으면 빈 글자 */
    String findChatSummary(UUID userId);
}
