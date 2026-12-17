package ur.here.common.service.port;

import java.time.Duration;

/**
 * 감시자 하나가 쓰는 순서대로 실행되는 실행기. 이벤트와 타이머가 한 줄로 처리되어 서로 끼어들지 않는다.
 * 테스트에서는 시간을 직접 넘기는 Fake로 바꾼다.
 */
public interface SerialScheduler {

    void execute(Runnable task);

    /** delay 뒤에 한 번 실행한다 */
    Cancellable schedule(Duration delay, Runnable task);

    /** every 뒤부터 every마다 반복한다(앞 실행이 끝난 뒤부터 잰다) */
    Cancellable repeat(Duration every, Runnable task);

    void shutdown();

    interface Cancellable {
        void cancel();
    }

    interface Factory {
        SerialScheduler create();
    }
}
