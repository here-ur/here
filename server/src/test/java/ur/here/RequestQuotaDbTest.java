package ur.here;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.exception.RetryLaterException;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;

/**
 * 회원별 요청 횟수 한도를 실제 DB로 확인한다. 한도 값은 V5가 넣은 것이다.
 */
class RequestQuotaDbTest extends ApiDbTest {

    @Autowired
    private RequestQuota requestQuota;

    @Test
    void 한도의_숫자는_이관_전과_같다() {
        // given / when
        List<String> limits = ADMIN.sql("""
                select resource || ' ' || per_minute || ' ' || coalesce(cast(per_day as text), '없음')
                from public.request_limits order by resource""").query(String.class).list();

        // then
        assertThat(limits).containsExactly(
                "chat 20 200", "home_greeting 10 100", "realtime 5 없음", "text_request 20 없음", "voice_memory 60 2000");
    }

    @Test
    void 일분_한도를_넘으면_다음_1분까지_남은_초와_함께_막는다() {
        // given
        useTimes(RequestKind.HOME_GREETING, 10);

        // when
        RetryLaterException failure = failureOf(RequestKind.HOME_GREETING);

        // then
        assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.REQUEST_LIMIT_EXCEEDED);
        assertThat(failure.getRetryAfterSeconds()).isEqualTo(60);
    }

    @Test
    void 하루_한도를_넘으면_하루가_바뀔_때까지_막는다() {
        // given: 오늘 이미 100번 요청함
        ADMIN.sql("""
                insert into public.api_usage_windows (user_id, resource, window_seconds, window_start, used)
                values (:u, 'home_greeting', 86400, :start, 100)""")
                .param("u", userId).param("start", NOW.getEpochSecond() - 3 * 3600).update();

        // when
        RetryLaterException failure = failureOf(RequestKind.HOME_GREETING);

        // then: 하루는 UTC 자정(한국 오전 9시)에 바뀐다. 지금은 한국 12시
        assertThat(failure.getRetryAfterSeconds()).isEqualTo(21 * 3600);
    }

    @Test
    void 막힌_요청은_횟수에_넣지_않는다() {
        // given
        useTimes(RequestKind.HOME_GREETING, 10);
        failureOf(RequestKind.HOME_GREETING);

        // when
        List<Integer> usedCounts = ADMIN.sql("select used from public.api_usage_windows where user_id = :u")
                .param("u", userId).query(Integer.class).list();

        // then: 1분과 하루 두 줄
        assertThat(usedCounts).containsExactly(10, 10);
    }

    @Test
    void 한도는_회원과_기능마다_따로_센다() {
        // given
        useTimes(RequestKind.HOME_GREETING, 10);

        // when
        requestQuota.use(otherUserId, RequestKind.HOME_GREETING);
        requestQuota.use(userId, RequestKind.CHAT);

        // then
        int counted = ADMIN.sql("select count(*) from public.api_usage_windows where used = 1").query(Integer.class).single();
        assertThat(counted).isEqualTo(4);
    }

    @Test
    void 횟수를_확인하지_못하면_통과시키지_않는다() {
        // given
        ADMIN.sql("alter table public.api_usage_windows rename to missing_table").update();

        // when
        BusinessException failure;
        try {
            failure = catchThrowableOfType(BusinessException.class, () -> requestQuota.use(userId, RequestKind.CHAT));
        } finally {
            ADMIN.sql("alter table public.missing_table rename to api_usage_windows").update();
        }

        // then
        assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.REQUEST_LIMIT_UNAVAILABLE);
    }

    private void useTimes(RequestKind kind, int times) {
        for (int i = 0; i < times; i++) {
            requestQuota.use(userId, kind);
        }
    }

    private RetryLaterException failureOf(RequestKind kind) {
        return catchThrowableOfType(RetryLaterException.class, () -> requestQuota.use(userId, kind));
    }
}
