package ur.here.member.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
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
import ur.here.member.domain.Member;
import ur.here.member.domain.enums.Gender;

/**
 * 실제 Postgres(17)에 이관 환경과 같은 테이블·RLS를 만들고, Flyway 마이그레이션을 적용해 앱 계정(here_api) + JPA로 확인한다.
 */
@SpringBootTest(properties = "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1")
class MemberRepositoryImplTest {

    private static final EmbeddedPostgres POSTGRES = start();
    private static final JdbcClient ADMIN = JdbcClient.create(POSTGRES.getPostgresDatabase());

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

    @Autowired
    private MemberRepositoryImpl repository;

    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ADMIN.sql("delete from public.members").update();
        ADMIN.sql("insert into public.members (user_id) values (:me), (:other)").param("me", me).param("other", other).update();
    }

    @Test
    void 탈퇴하지_않은_본인은_활동_중인_회원으로_읽는다() {
        // given / when
        Optional<Member> member = repository.findByUserId(me);

        // then
        assertThat(member).hasValueSatisfying(m -> {
            assertThat(m.getUserId()).isEqualTo(me);
            assertThat(m.isWithdrawn()).isFalse();
        });
    }

    @Test
    void 탈퇴_시각이_있으면_탈퇴한_회원으로_읽는다() {
        // given
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        ADMIN.sql("update public.members set withdrawn_at = :at where user_id = :me")
                .param("at", Timestamp.from(at)).param("me", me).update();

        // when
        Optional<Member> member = repository.findByUserId(me);

        // then
        assertThat(member).hasValueSatisfying(m -> assertThat(m.getWithdrawnAt()).isEqualTo(at));
    }

    @Test
    void 회원의_모든_열을_읽는다() {
        // given: 성별·생년월일·닉네임을 넣은 회원
        ADMIN.sql("""
                update public.members
                set nickname = '일로', gender = 'female', birth_date = '1999-01-01', basics_required = false
                where user_id = :me""").param("me", me).update();

        // when
        Member member = repository.findByUserId(me).orElseThrow();

        // then: DB 문자열 female이 enum으로 바뀌어 읽힘
        assertThat(member.getNickname()).isEqualTo("일로");
        assertThat(member.getGender()).isEqualTo(Gender.FEMALE);
        assertThat(member.getBirthDate()).isEqualTo(LocalDate.parse("1999-01-01"));
        assertThat(member.isBasicsRequired()).isFalse();
        assertThat(member.getJoinedAt()).isNotNull();
    }

    @Test
    void 가입하지_않은_회원은_없는_것으로_읽는다() {
        // given / when / then
        assertThat(repository.findByUserId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void 다른_회원이_있어도_요청한_회원_한_명만_읽는다() {
        // given / when
        Optional<Member> member = repository.findByUserId(other);

        // then
        assertThat(member).hasValueSatisfying(m -> assertThat(m.getUserId()).isEqualTo(other));
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
