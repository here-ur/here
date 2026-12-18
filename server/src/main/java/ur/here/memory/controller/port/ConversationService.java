package ur.here.memory.controller.port;

/**
 * 계정에 저장된 대화. 지금은 보관 기간 정리만 있다.
 */
public interface ConversationService {

    /** 보관 기간(30일)이 끝난 대화 원문과 빈 대화 묶음을 지운다. 지운 원문 수를 돌려준다 */
    int deleteExpiredMessages();
}
