package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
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
import ur.here.member.service.port.MemberRepository;
import ur.here.memory.service.port.ConversationRepository;
import ur.here.report.service.port.ActivityRepository;

/**
 * 오래된 기록 정리(예전 DB 크론 4개)를 실제 Postgres에서 확인한다.
 * 기준 시각(지금 - 보관 기간, 예: 30일 전)을 직접 넘기고 그 바로 앞뒤 행을 넣어,
 * 딱 보관 기간이 된 행을 예전 SQL과 같게(< 와 <=) 다루는지 본다.
 */
@SpringBootTest(properties = "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1")
class CleanupDbTest {

    private static final EmbeddedPostgres POSTGRES = start();
    private static final JdbcClient ADMIN = JdbcClient.create(POSTGRES.getPostgresDatabase());

    /** 기준 시각과, 그보다 1마이크로초 늦은 시각(DB가 저장하는 가장 작은 차이) */
    private static final Instant CUTOFF = Instant.parse("2026-11-18T03:00:00Z");
    private static final Instant JUST_AFTER = CUTOFF.plusNanos(1_000);
    private static final Instant JUST_BEFORE = CUTOFF.minusNanos(1_000);
    /** 정리를 돌리는 시각과, 그때 탈퇴 확정 계정에 거는 차단 기한(지금 + 100년) */
    private static final Instant NOW = Instant.parse("2026-12-18T03:00:00Z");
    private static final Instant BANNED_UNTIL = Instant.parse("2126-12-18T03:00:00Z");
    /** 활동 기록 기준 날짜(오늘 - 365일)와 그 하루 전 */
    private static final LocalDate ACTIVITY_CUTOFF = LocalDate.parse("2025-12-19");
    private static final LocalDate EXPIRED_DAY = ACTIVITY_CUTOFF.minusDays(1);

    static {
        try {
            ADMIN.sql(new ClassPathResource("db/test-schema.sql").getContentAsString(StandardCharsets.UTF_8)).update();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
    private ConversationRepository conversationRepository;

    @Autowired
    private ActivityRepository activityRepository;

    @Autowired
    private MemberRepository memberRepository;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ADMIN.sql("delete from auth.users").update();
        insertMember(userId, null);
    }

    @Test
    void 대화_원문은_딱_30일이_된_것부터_지운다() {
        // given: 같은 묶음에 기준 시각 정각 원문, 다른 묶음에 1마이크로초 늦은 원문
        UUID oldBatch = insertBatch();
        UUID keptBatch = insertBatch();
        UUID atCutoff = insertMessage(oldBatch, CUTOFF);
        UUID afterCutoff = insertMessage(keptBatch, JUST_AFTER);

        // when
        int deleted = conversationRepository.deleteMessagesCreatedAtOrBefore(CUTOFF);
        conversationRepository.deleteEmptyBatches();

        // then: 정각(<=)은 지우고, 늦은 것은 남김. 원문이 없어진 묶음도 지움
        assertThat(deleted).isEqualTo(1);
        assertThat(ids("select id from public.conversation_messages")).containsExactly(afterCutoff).doesNotContain(atCutoff);
        assertThat(ids("select id from public.conversation_batches")).containsExactly(keptBatch);
    }

    @Test
    void 활동_기록은_365일을_넘긴_날부터_지운다() {
        // given: 기준 날짜(오늘 - 365일)의 하루 전과 당일
        insertActivityDay(EXPIRED_DAY);
        insertActivityDay(ACTIVITY_CUTOFF);

        // when
        int deleted = activityRepository.deleteDaysBefore(ACTIVITY_CUTOFF);

        // then: 하루 전은 지우고, 당일은 남김(<)
        assertThat(deleted).isEqualTo(1);
        assertThat(days("select day from public.activity_days")).containsExactly(ACTIVITY_CUTOFF);
    }

    @Test
    void 날짜별_표정과_연습_기록도_같은_기준으로_지운다() {
        // given: 기준 하루 전의 표정(사용자가 고친 것)과 연습 기록
        insertChoice("mine", EXPIRED_DAY);
        insertPractice(EXPIRED_DAY);

        // when
        int deletedChoices = activityRepository.deleteChoicesBefore(ACTIVITY_CUTOFF, "sky");
        int deletedPractices = activityRepository.deletePracticeEventsBefore(ACTIVITY_CUTOFF);

        // then
        assertThat(deletedChoices).isEqualTo(1);
        assertThat(deletedPractices).isEqualTo(1);
    }

    @Test
    void 표정_고르기_허락_설정은_날짜가_오래돼도_남긴다() {
        // given: 허락 설정은 날짜 없이 1970-01-01로 저장된다(앱과 같게)
        insertChoice("sky", LocalDate.parse("1970-01-01"));

        // when
        int deleted = activityRepository.deleteChoicesBefore(ACTIVITY_CUTOFF, "sky");

        // then
        assertThat(deleted).isZero();
        assertThat(ADMIN.sql("select kind from public.activity_choices").query(String.class).list()).containsExactly("sky");
    }

    @Test
    void 탈퇴_신청_후_딱_7일이_된_계정부터_로그인을_막는다() {
        // given: 기준 시각(지금 - 7일) 정각에 신청한 회원, 1마이크로초 늦게 신청한 회원
        UUID atCutoff = UUID.randomUUID();
        UUID afterCutoff = UUID.randomUUID();
        insertMember(atCutoff, CUTOFF);
        insertMember(afterCutoff, JUST_AFTER);

        // when
        int banned = memberRepository.banWithdrawnBefore(CUTOFF, NOW, BANNED_UNTIL);

        // then: 정각(<=)은 막고, 늦은 회원은 아직 유예 중
        assertThat(banned).isEqualTo(1);
        assertThat(bannedUntilOf(atCutoff)).isEqualTo(BANNED_UNTIL);
        assertThat(bannedUntilOf(afterCutoff)).isNull();
    }

    @Test
    void 이미_차단_중인_계정은_차단_기한을_바꾸지_않는다() {
        // given: 탈퇴가 확정됐고 이미 더 긴 기한으로 차단된 회원
        UUID alreadyBanned = UUID.randomUUID();
        insertMember(alreadyBanned, CUTOFF);
        Instant laterBan = Instant.parse("2127-01-01T00:00:00Z");
        ADMIN.sql("update auth.users set banned_until = :until where id = :id")
                .param("until", Timestamp.from(laterBan)).param("id", alreadyBanned).update();

        // when
        int banned = memberRepository.banWithdrawnBefore(CUTOFF, NOW, BANNED_UNTIL);

        // then
        assertThat(banned).isZero();
        assertThat(bannedUntilOf(alreadyBanned)).isEqualTo(laterBan);
    }

    @Test
    void 보관_기간이_끝난_탈퇴_회원은_계정과_데이터를_함께_지운다() {
        // given: 정각에 신청한 회원(활동 기록 있음), 1마이크로초 늦게 신청한 회원
        UUID atCutoff = UUID.randomUUID();
        UUID afterCutoff = UUID.randomUUID();
        insertMember(atCutoff, CUTOFF);
        insertMember(afterCutoff, JUST_AFTER);
        ADMIN.sql("insert into public.activity_days (user_id, day) values (:u, current_date)").param("u", atCutoff).update();

        // when
        int deleted = memberRepository.deleteWithdrawnBefore(CUTOFF);

        // then: 계정을 지우면 회원과 활동 기록이 외래키로 함께 지워짐
        assertThat(deleted).isEqualTo(1);
        assertThat(ids("select id from auth.users")).contains(afterCutoff, userId).doesNotContain(atCutoff);
        assertThat(ids("select user_id from public.members")).doesNotContain(atCutoff);
        assertThat(ids("select user_id from public.activity_days")).doesNotContain(atCutoff);
    }

    private void insertMember(UUID id, Instant withdrawnAt) {
        Timestamp withdrawn = withdrawnAt == null ? null : Timestamp.from(withdrawnAt);
        ADMIN.sql("insert into public.members (user_id, withdrawn_at) values (:u, :w)")
                .param("u", id).param("w", withdrawn).update();
    }

    private UUID insertBatch() {
        UUID id = UUID.randomUUID();
        ADMIN.sql("insert into public.conversation_batches (user_id, id) values (:u, :id)")
                .param("u", userId).param("id", id).update();
        return id;
    }

    private UUID insertMessage(UUID batchId, Instant createdAt) {
        UUID id = UUID.randomUUID();
        ADMIN.sql("""
                insert into public.conversation_messages (user_id, id, batch_id, role, content, created_at)
                values (:u, :id, :b, 'user', 'hello', :at)""")
                .param("u", userId).param("id", id).param("b", batchId).param("at", Timestamp.from(createdAt))
                .update();
        return id;
    }

    private void insertActivityDay(LocalDate day) {
        ADMIN.sql("insert into public.activity_days (user_id, day) values (:u, :d)")
                .param("u", userId).param("d", Date.valueOf(day)).update();
    }

    private void insertChoice(String kind, LocalDate day) {
        ADMIN.sql("insert into public.activity_choices (user_id, kind, day) values (:u, :k, :d)")
                .param("u", userId).param("k", kind).param("d", Date.valueOf(day)).update();
    }

    private void insertPractice(LocalDate day) {
        ADMIN.sql("insert into public.practice_events (user_id, day, practice_id, action) values (:u, :d, 'walk', 'done')")
                .param("u", userId).param("d", Date.valueOf(day)).update();
    }

    private Instant bannedUntilOf(UUID id) {
        // 차단하지 않은 계정은 null이라 행 단위로 읽는다
        List<Timestamp> until = ADMIN.sql("select banned_until from auth.users where id = :id").param("id", id)
                .query((rs, rowNum) -> rs.getTimestamp(1)).list();
        Timestamp value = until.getFirst();
        if (value == null) {
            return null;
        }
        return value.toInstant();
    }

    private List<LocalDate> days(String sql) {
        return ADMIN.sql(sql).query(LocalDate.class).list();
    }

    private List<UUID> ids(String sql) {
        return ADMIN.sql(sql).query(UUID.class).list();
    }
}
