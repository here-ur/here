package ur.here.voice.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import ur.here.common.fake.FakeClock;
import ur.here.voice.controller.port.VoiceWatchService;
import ur.here.voice.domain.dto.CallCheckResult;
import ur.here.voice.domain.dto.WatchTargetResult;
import ur.here.voice.service.VoiceWatchServiceImpl;
import ur.here.voice.service.port.VoiceCallRepository;

/**
 * 실제 Postgres(17)에 이관 환경과 같은 테이블·제약·RLS를 만들고, Flyway 마이그레이션을 실제로 적용해 앱 계정(here_api)으로 확인한다.
 */
@SpringBootTest(properties = {
        "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1",
        "here.voice-watch.enabled=false"})
class VoiceWatchDbTest {

    private static final EmbeddedPostgres POSTGRES = start();
    private static final JdbcClient ADMIN = JdbcClient.create(POSTGRES.getPostgresDatabase());

    static {
        try {
            ADMIN.sql(new ClassPathResource("db/test-schema.sql").getContentAsString(StandardCharsets.UTF_8)).update();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // 배포 때처럼 관리자 계정으로 마이그레이션을 적용한다(앱은 관리자 계정을 갖지 않음)
        Flyway.configure()
                .dataSource(POSTGRES.getPostgresDatabase())
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load()
                .migrate();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("HERE_DB_URL", () -> "jdbc:postgresql://localhost:" + POSTGRES.getPort() + "/postgres");
        registry.add("HERE_DB_USER", () -> "here_api");
        registry.add("spring.datasource.password", () -> "test");
    }

    @AfterAll
    static void stop() throws IOException {
        POSTGRES.close();
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired
    private VoiceWatchService service;

    @Autowired
    private JdbcClient apiAccount;

    @Autowired
    private VoiceCallRepository voiceCallRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ADMIN.sql("delete from public.voice_watch_jobs").update();
        ADMIN.sql("delete from public.voice_usage_sessions").update();
        ADMIN.sql("delete from public.members").update();
        ADMIN.sql("insert into public.members (user_id) values (:u)").param("u", userId).update();
        // 한도를 바꾸는 테스트가 있어, 매번 기본 한도로 맞춘다(한 테스트가 실패해도 다른 테스트에 남지 않게)
        ADMIN.sql("update public.voice_usage_limits set per_call_seconds = 300, per_day_seconds = 600, per_month_seconds = 1800")
                .update();
    }

    private UUID insertActiveCall(UUID owner, int startedSecondsAgo, int deadlineInSeconds) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.voice_usage_sessions
                  (id, user_id, token_hash, state, reserved_at, reservation_expires_at, provider_session_id, started_at, deadline_at)
                values (:id, :u, repeat('a', 64), 'active', now() - make_interval(secs => :ago + 5), now(), 'sess_test',
                        now() - make_interval(secs => :ago), now() + make_interval(secs => :left))""")
                .param("id", id).param("u", owner).param("ago", startedSecondsAgo).param("left", deadlineInSeconds)
                .update();
        return id;
    }

    @Test
    void 앱_계정은_RLS가_켜진_테이블도_모든_회원의_행을_읽는다() {
        // given: 통화 테이블은 Supabase에서 복사해 RLS가 켜져 있다
        insertActiveCall(userId, 10, 290);

        // when
        long count = apiAccount.sql("select count(*) from public.voice_usage_sessions").query(Long.class).single();

        // then
        assertThat(count).isEqualTo(1);
    }

    @Test
    void 나중에_마이그레이션으로_만든_테이블도_앱_계정이_바로_쓸_수_있다() {
        // given: 관리자 계정이 새 테이블을 만든다(팀원이 V3 파일을 더한 것처럼)
        ADMIN.sql("create table if not exists public.later_table (id int primary key)").update();
        ADMIN.sql("alter table public.later_table enable row level security").update();

        // when
        apiAccount.sql("insert into public.later_table values (1) on conflict do nothing").update();

        // then
        assertThat(apiAccount.sql("select count(*) from public.later_table").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void 앱_계정은_테이블_구조를_바꿀_수_없다() {
        // given / when / then
        assertThatThrownBy(() -> apiAccount.sql("alter table public.voice_usage_limits add column x int").update())
                .rootCause().hasMessageContaining("must be owner");
    }

    @Test
    void 감시자가_없는_열린_통화를_맡고_다시_맡지_않는다() {
        // given
        UUID callId = insertActiveCall(userId, 10, 290);

        // when
        List<WatchTargetResult> firstTargets = service.claimUnwatched(20);
        List<WatchTargetResult> secondTargets = service.claimUnwatched(20);

        // then
        assertThat(firstTargets).extracting(WatchTargetResult::getCallId).containsExactly(callId);
        assertThat(secondTargets).isEmpty();
    }

    @Test
    void 스케줄러_여러_개가_동시에_돌아도_한_통화는_한_감시자만_맡는다() throws Exception {
        // given
        insertActiveCall(userId, 10, 290);
        int racers = 4;
        ExecutorService pool = Executors.newFixedThreadPool(racers);
        CountDownLatch ready = new CountDownLatch(racers);
        List<Callable<Integer>> claims = new ArrayList<>();
        for (int i = 0; i < racers; i++) {
            claims.add(() -> {
                ready.countDown();
                ready.await();
                return service.claimUnwatched(20).size();
            });
        }

        // when
        int total = 0;
        for (Future<Integer> f : pool.invokeAll(claims)) {
            total += f.get();
        }
        pool.shutdown();

        // then
        assertThat(total).isEqualTo(1);
        assertThat(ADMIN.sql("select count(*) from public.voice_watch_jobs").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void 닫힌_걸_확인하면_DB_제약을_지키며_통화를_종료로_남긴다() {
        // given
        UUID callId = insertActiveCall(userId, 60, 240);
        WatchTargetResult target = service.claimUnwatched(20).getFirst();

        // when
        boolean confirmed = service.confirmClosed(target.getWatchId(), callId, new BigDecimal("59.5"));
        boolean again = service.confirmClosed(target.getWatchId(), callId, new BigDecimal("59.5"));

        // then
        assertThat(confirmed).isTrue();
        assertThat(again).isTrue();
        assertThat(ADMIN.sql("select state || ':' || provider_usage_seconds || ':' || (ended_at is not null) from public.voice_usage_sessions where id = :id")
                .param("id", callId).query(String.class).single()).isEqualTo("closed:59.5:true");
        assertThat(ADMIN.sql("select outcome from public.voice_watch_jobs where id = :id").param("id", target.getWatchId())
                .query(String.class).single()).isEqualTo("closed");
    }

    @Test
    void 확인하지_못하면_통화는_끊는_중으로_남는다() {
        // given
        UUID callId = insertActiveCall(userId, 60, 240);
        WatchTargetResult target = service.claimUnwatched(20).getFirst();

        // when
        service.fail(target.getWatchId(), callId);

        // then
        assertThat(ADMIN.sql("select state || ':' || (close_requested_at is not null) from public.voice_usage_sessions where id = :id")
                .param("id", callId).query(String.class).single()).isEqualTo("closing:true");
        assertThat(service.claimUnwatched(20)).extracting(WatchTargetResult::getCallId).containsExactly(callId);
    }

    @Test
    void 여러_통화를_맡을_때_탈퇴한_회원의_통화만_끊을_대상으로_표시한다() {
        // given: 활동 중인 회원과 탈퇴한 회원의 통화
        UUID withdrawn = UUID.randomUUID();
        ADMIN.sql("insert into public.members (user_id, withdrawn_at) values (:u, now())").param("u", withdrawn).update();
        UUID activeCall = insertActiveCall(userId, 10, 290);
        UUID withdrawnCall = insertActiveCall(withdrawn, 10, 290);

        // when
        List<WatchTargetResult> targets = service.claimUnwatched(20);

        // then
        assertThat(targets).hasSize(2);
        assertThat(targets).filteredOn(t -> t.getCallId().equals(activeCall))
                .singleElement().extracting(WatchTargetResult::isCloseDue).isEqualTo(false);
        assertThat(targets).filteredOn(t -> t.getCallId().equals(withdrawnCall))
                .singleElement().extracting(WatchTargetResult::isCloseDue).isEqualTo(true);
    }

    @Test
    void 끝난_통화의_오래된_감시_기록만_지운다() {
        // given: 끝난 통화의 오래된 기록, 끝난 통화의 최근 기록, 진행 중인 통화의 오래된 기록
        UUID otherUser = UUID.randomUUID();
        ADMIN.sql("insert into public.members (user_id) values (:u)").param("u", otherUser).update();
        UUID closedCall = insertActiveCall(userId, 60, 240);
        UUID activeCall = insertActiveCall(otherUser, 60, 240);
        ADMIN.sql("update public.voice_usage_sessions set state = 'closed', ended_at = now() where id = :id")
                .param("id", closedCall).update();
        UUID oldOfClosed = insertWatch(closedCall, Duration.ofDays(2));
        UUID recentOfClosed = insertWatch(closedCall, Duration.ofHours(1));
        UUID oldOfActive = insertWatch(activeCall, Duration.ofDays(2));

        // when
        int deleted = service.deleteOldWatches();

        // then
        assertThat(deleted).isEqualTo(1);
        List<UUID> remainingWatchIds = ADMIN.sql("select id from public.voice_watch_jobs").query(UUID.class).list();
        assertThat(remainingWatchIds).containsExactlyInAnyOrder(recentOfClosed, oldOfActive).doesNotContain(oldOfClosed);
    }

    /** expiredAgo 전에 유효 기간이 끝난 감시 기록을 넣는다 */
    private UUID insertWatch(UUID callId, Duration expiredAgo) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.voice_watch_jobs (id, call_id, token_hash, expires_at, finished_at, outcome)
                values (:id, :call, md5(random()::text) || md5(random()::text), now() - make_interval(secs => :ago),
                        now() - make_interval(secs => :ago), 'closed')""")
                .param("id", id).param("call", callId).param("ago", expiredAgo.toSeconds())
                .update();
        return id;
    }

    @Test
    void 관리_화면에서_한도를_바꾸면_다음_통화부터_적용된다() {
        // given: 회당 한도를 1분으로 낮춤
        ADMIN.sql("update public.voice_usage_limits set per_call_seconds = 60").update();
        UUID callId = insertActiveCall(userId, 1, 19);
        ADMIN.sql("update public.voice_usage_sessions set metering_start_confirmed = false where id = :id").param("id", callId).update();
        WatchTargetResult target = service.claimUnwatched(20).getFirst();

        // when
        var check = service.confirmStarted(target.getWatchId(), callId);

        // then
        Instant startedAt = ADMIN.sql("select started_at from public.voice_usage_sessions where id = :id").param("id", callId)
                .query(java.sql.Timestamp.class).single().toInstant();
        assertThat(java.time.Duration.between(startedAt, check.getDeadlineAt()).toSeconds()).isEqualTo(60);
    }

    @Test
    void 잘못된_한도는_DB가_막는다() {
        // given / when / then: 하루 한도가 회당 한도보다 작음
        assertThatThrownBy(() -> ADMIN.sql("update public.voice_usage_limits set per_day_seconds = 100").update())
                .hasMessageContaining("voice_usage_limits_check");
    }

    @Test
    void 통화가_시작되면_오늘_쓴_만큼_빼고_마감을_정한다() {
        // given: 한국 낮 12시로 고정(자정 근처에 돌려도 "오늘"이 바뀌지 않게). 오늘 8분 쓴 통화 + 준비 중인 새 통화
        Instant noon = Instant.parse("2026-12-16T03:00:00Z");
        VoiceWatchService noonService = new VoiceWatchServiceImpl(voiceCallRepository, new FakeClock(noon));
        insertCallAt("closed", noon.minusSeconds(1140), noon.minusSeconds(840), noon.minusSeconds(660), true);
        UUID callId = insertCallAt("active", noon.minusSeconds(1), noon.plusSeconds(19), null, false);
        WatchTargetResult target = transactionTemplate.execute(status -> noonService.claimUnwatched(20).getFirst());

        // when
        CallCheckResult check = transactionTemplate.execute(
                status -> noonService.confirmStarted(target.getWatchId(), callId));

        // then: 하루 10분 - 8분 = 2분
        assertThat(check.getDeadlineAt()).isEqualTo(noon.plusSeconds(120));
    }

    private UUID insertCallAt(String state, Instant startedAt, Instant deadlineAt, Instant endedAt, boolean startConfirmed) {
        UUID id = UUID.randomUUID();
        Timestamp started = Timestamp.from(startedAt);
        Timestamp ended = endedAt == null ? null : Timestamp.from(endedAt);
        ADMIN.sql("""
                insert into public.voice_usage_sessions
                  (id, user_id, token_hash, state, reserved_at, reservation_expires_at, provider_session_id,
                   started_at, deadline_at, ended_at, metering_start_confirmed)
                values (:id, :u, repeat('b', 64), :state, :started, :started, 'sess_fixed', :started, :deadline, :ended, :confirmed)""")
                .param("id", id).param("u", userId).param("state", state).param("started", started)
                .param("deadline", Timestamp.from(deadlineAt)).param("ended", ended).param("confirmed", startConfirmed)
                .update();
        return id;
    }
}
