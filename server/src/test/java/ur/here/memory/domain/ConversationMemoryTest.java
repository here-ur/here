package ur.here.memory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.memory.domain.enums.MemoryStatus;

class ConversationMemoryTest {

    private static final Instant START = Instant.parse("2026-12-18T03:00:00Z");
    /** DB가 저장하는 가장 작은 시간 차이 */
    private static final Duration MICRO = Duration.ofNanos(1_000);

    private final UUID userId = UUID.randomUUID();
    private final UUID batchId = UUID.randomUUID();

    /** attempts번 시도해 모두 실패한 기억. 마지막 실패 시각이 lastFailedAt이고, 그 앞 시도는 하루씩 간격을 둔다 */
    private ConversationMemory failedTimes(int attempts, Instant lastFailedAt) {
        Instant at = lastFailedAt.minus(Duration.ofDays(attempts - 1));
        ConversationMemory memory = ConversationMemory.startForBatch(userId, batchId, at);
        memory.fail(memory.getLease(), at);
        for (int i = 2; i <= attempts; i++) {
            at = at.plus(Duration.ofDays(1));
            memory.retry(at);
            memory.fail(memory.getLease(), at);
        }
        return memory;
    }

    @Test
    void 대화_묶음의_기억_키는_Next와_같다() {
        // given
        UUID batch = UUID.fromString("00000000-0000-0000-0000-000000000001");

        // when
        String key = ConversationMemory.sourceKeyOfBatch(batch);

        // then: sha256("conversation:" + 묶음 ID)
        assertThat(key).isEqualTo("8806af76e10a0626f526edf05874fa459a48eefc7a4d0e8c037e4e0ab8324e99");
    }

    @Test
    void 처음_시작하면_첫_시도로_처리_중이다() {
        // given / when
        ConversationMemory memory = ConversationMemory.startForBatch(userId, batchId, START);

        // then: DB 기본값을 쓰지 않고 제약에 맞는 값을 모두 채운다
        assertThat(memory.getStatus()).isEqualTo(MemoryStatus.PENDING);
        assertThat(memory.getAttempts()).isEqualTo(1);
        assertThat(memory.getSummary()).isEmpty();
        assertThat(memory.getEmbeddingModel()).isEqualTo("text-embedding-3-large");
        assertThat(memory.getId()).isNotNull();
        assertThat(memory.getLease()).isNotNull();
    }

    @Test
    void 처리_중인_행은_딱_2분이_지나야_다시_시작한다() {
        // given
        ConversationMemory memory = ConversationMemory.startForBatch(userId, batchId, START);
        Instant leaseEnd = START.plus(Duration.ofMinutes(2));

        // when / then
        assertThat(memory.isRetryDue(leaseEnd.minus(MICRO))).isFalse();
        assertThat(memory.isRetryDue(leaseEnd)).isTrue();
    }

    @Test
    void 한_번_실패하면_딱_1분_뒤에_다시_시작한다() {
        // given
        ConversationMemory memory = failedTimes(1, START);
        Instant retryAt = START.plus(Duration.ofMinutes(1));

        // when / then
        assertThat(memory.isRetryDue(retryAt.minus(MICRO))).isFalse();
        assertThat(memory.isRetryDue(retryAt)).isTrue();
    }

    @Test
    void 두_번_실패하면_딱_5분_뒤에_다시_시작한다() {
        // given
        ConversationMemory memory = failedTimes(2, START);
        Instant retryAt = START.plus(Duration.ofMinutes(5));
        Instant justBefore = retryAt.minus(MICRO);

        // when / then
        assertThat(memory.isRetryDue(justBefore)).isFalse();
        assertThat(memory.isRetryDue(retryAt)).isTrue();
    }

    @Test
    void 세_번_실패하면_딱_30분_뒤에_다시_시작한다() {
        // given
        ConversationMemory memory = failedTimes(3, START);
        Instant retryAt = START.plus(Duration.ofMinutes(30));
        Instant justBefore = retryAt.minus(MICRO);

        // when / then
        assertThat(memory.isRetryDue(justBefore)).isFalse();
        assertThat(memory.isRetryDue(retryAt)).isTrue();
    }

    @Test
    void 네_번_실패하면_딱_2시간_뒤에_다시_시작한다() {
        // given
        ConversationMemory memory = failedTimes(4, START);
        Instant retryAt = START.plus(Duration.ofHours(2));
        Instant justBefore = retryAt.minus(MICRO);

        // when / then
        assertThat(memory.isRetryDue(justBefore)).isFalse();
        assertThat(memory.isRetryDue(retryAt)).isTrue();
    }

    @Test
    void 다섯_번_실패하면_더_시작하지_않는다() {
        // given
        ConversationMemory memory = failedTimes(5, START);
        Instant aYearLater = START.plus(Duration.ofDays(365));

        // when / then
        assertThat(memory.getAttempts()).isEqualTo(5);
        assertThat(memory.isRetryDue(aYearLater)).isFalse();
    }

    @Test
    void 다시_시작하면_작업_번호가_바뀌고_시도_횟수가_는다() {
        // given
        ConversationMemory memory = failedTimes(1, START);
        UUID oldLease = memory.getLease();
        Instant retryAt = START.plus(Duration.ofMinutes(1));

        // when
        memory.retry(retryAt);

        // then
        assertThat(memory.getStatus()).isEqualTo(MemoryStatus.PENDING);
        assertThat(memory.getAttempts()).isEqualTo(2);
        assertThat(memory.getLease()).isNotEqualTo(oldLease);
    }

    @Test
    void 시작한_지_2분이_되기_전에만_결과를_저장한다() {
        // given
        ConversationMemory memory = ConversationMemory.startForBatch(userId, batchId, START);
        Instant leaseEnd = START.plus(Duration.ofMinutes(2));

        // when / then
        assertThat(memory.canComplete(memory.getLease(), leaseEnd.minus(MICRO))).isTrue();
        assertThat(memory.canComplete(memory.getLease(), leaseEnd)).isFalse();
    }

    @Test
    void 다른_곳이_다시_시작했으면_앞_작업_번호의_결과는_저장하지_않는다() {
        // given: 앞 작업 번호로 시작했다가 2분이 지나 다른 곳이 다시 시작함
        ConversationMemory memory = ConversationMemory.startForBatch(userId, batchId, START);
        UUID oldLease = memory.getLease();
        Instant retakenAt = START.plus(Duration.ofMinutes(2));
        memory.retry(retakenAt);

        // when / then
        assertThat(memory.canComplete(oldLease, retakenAt)).isFalse();
    }

    @Test
    void 다른_곳이_다시_시작했으면_앞_작업_번호의_실패는_남기지_않는다() {
        // given
        ConversationMemory memory = ConversationMemory.startForBatch(userId, batchId, START);
        UUID oldLease = memory.getLease();
        Instant retakenAt = START.plus(Duration.ofMinutes(2));
        memory.retry(retakenAt);
        Instant oldWorkerFailedAt = START.plus(Duration.ofMinutes(3));

        // when
        memory.fail(oldLease, oldWorkerFailedAt);

        // then
        assertThat(memory.getStatus()).isEqualTo(MemoryStatus.PENDING);
    }
}
