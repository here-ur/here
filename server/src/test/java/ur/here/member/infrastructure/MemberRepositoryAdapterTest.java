package ur.here.member.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import ur.here.global.db.MemberScope;
import ur.here.member.domain.Member;

/**
 * 실제 Postgres(17)에 Supabase와 같은 역할·RLS·auth.uid()를 만들어 두고, here_api 계정 + JPA로 확인한다.
 */
@SpringBootTest(properties = {
        "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1",
        // 연결 하나만 써서, 권한 전환이 다음 요청에 남지 않는지 같은 연결로 확인한다
        "spring.datasource.hikari.maximum-pool-size=1",
        "spring.datasource.hikari.minimum-idle=1"})
class MemberRepositoryAdapterTest {

    private static final EmbeddedPostgres POSTGRES = start();
    private static final JdbcClient ADMIN = JdbcClient.create(POSTGRES.getPostgresDatabase());

    static {
        // Supabase에 원래 있는 것: 로그인 사용자 역할과 auth.uid()
        ADMIN.sql("create role anon nologin").update();
        ADMIN.sql("create role authenticated nologin").update();
        ADMIN.sql("create schema auth").update();
        ADMIN.sql("""
                create function auth.uid() returns uuid language sql stable as $$
                  select coalesce(nullif(current_setting('request.jwt.claim.sub', true), ''),
                                  (nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub'))::uuid
                $$""").update();
        ADMIN.sql("grant usage on schema auth to authenticated").update();
        // 서버 전용 계정: 스스로는 권한 없음, authenticated로만 전환 가능
        ADMIN.sql("create role here_api login noinherit nocreatedb nocreaterole nobypassrls password 'test'").update();
        ADMIN.sql("grant authenticated to here_api").update();
        // 0001·0025와 같은 members 테이블과 RLS
        ADMIN.sql("create table public.members (user_id uuid primary key, display_name text, withdrawn_at timestamptz)").update();
        ADMIN.sql("alter table public.members enable row level security").update();
        ADMIN.sql("grant select on public.members to authenticated").update();
        ADMIN.sql("create policy members_read_self on public.members for select to authenticated using (user_id = auth.uid())").update();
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
    private MemberRepositoryAdapter repository;

    @Autowired
    private MemberJpaRepository jpa;

    @Autowired
    private MemberScope scope;

    @Autowired
    private JdbcClient jdbc;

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
    void 가입하지_않은_회원은_없는_것으로_읽는다() {
        // given / when / then
        assertThat(repository.findByUserId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void 회원_권한으로_JPA를_쓰면_RLS에_따라_본인_행만_보인다() {
        // given / when
        long visible = scope.asMember(me, Duration.ofSeconds(5), jpa::count);

        // then
        assertThat(visible).isEqualTo(1);
    }

    @Test
    void 회원_권한_없이_JPA로는_회원_데이터를_읽을_수_없다() {
        // given / when / then
        assertThatThrownBy(() -> jpa.findById(me)).rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void 트랜잭션이_끝나면_권한과_회원_ID가_연결에_남지_않는다() {
        // given
        scope.asMember(me, Duration.ofSeconds(5), () -> jpa.findById(me));

        // when: 연결이 하나뿐이라 같은 연결이 다시 쓰인다
        String role = jdbc.sql("select current_user").query(String.class).single();
        String claims = jdbc.sql("select coalesce(current_setting('request.jwt.claims', true), '')").query(String.class).single();

        // then
        assertThat(role).isEqualTo("here_api");
        assertThat(claims).isEmpty();
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
