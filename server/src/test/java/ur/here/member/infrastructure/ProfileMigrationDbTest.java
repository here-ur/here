package ur.here.member.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 로그인 계정 정보에 있던 프로필을 프로필 표로 옮기는 마이그레이션(V8).
 */
class ProfileMigrationDbTest {

    private static final UUID SAVED = UUID.randomUUID();
    private static final UUID RESET = UUID.randomUUID();
    private static final UUID UNKNOWN_VERSION = UUID.randomUUID();
    private static final UUID NEVER_SAVED = UUID.randomUUID();

    private static EmbeddedPostgres postgres;
    private static JdbcClient admin;

    /** 옮기기 전 DB에 회원 넷을 넣고 V8을 적용한다 */
    @BeforeAll
    static void migrate() throws IOException {
        postgres = EmbeddedPostgres.builder().start();
        admin = JdbcClient.create(postgres.getPostgresDatabase());
        admin.sql(new ClassPathResource("db/test-schema.sql").getContentAsString(StandardCharsets.UTF_8)).update();
        migrateTo("7");
        saveMember(SAVED, """
                {"here_profile_v1":{"version":1,"profile":{"companion":" 나비 ","nickname":"민수","shape":"cloud","color":"lavender",
                 "voice":"marin","style":"chat","concern":"work","support":"has","onboardingAnswers":{"lately":"조금 지쳤어요"}}}}""");
        saveMember(RESET, "{\"here_profile_v1\":{\"version\":1,\"profile\":null}}");
        saveMember(UNKNOWN_VERSION, "{\"here_profile_v1\":{\"version\":2,\"profile\":{\"companion\":\"나비\"}}}");
        saveMember(NEVER_SAVED, "{}");
        migrateTo("8");
    }

    @AfterAll
    static void stop() throws IOException {
        postgres.close();
    }

    @Test
    void 저장해_둔_프로필을_옮긴다() {
        // given / when
        String moved = admin.sql("""
                select concat_ws('|', companion_name, nickname, shape, color, voice, talk_style, concern_code, support_code, lately_answer)
                from public.member_profiles where user_id = :u""").param("u", SAVED).query(String.class).single();

        // then
        assertThat(moved).isEqualTo("나비|민수|cloud|lavender|marin|chat|work|has|조금 지쳤어요");
    }

    @Test
    void 처음부터_다시_만들려고_지운_회원은_지운_상태로_옮긴다() {
        // given / when
        int resetCount = admin.sql("select count(*) from public.member_profiles where user_id = :u and companion_name is null")
                .param("u", RESET).query(Integer.class).single();

        // then
        assertThat(resetCount).isEqualTo(1);
    }

    @Test
    void 저장한_적이_없거나_모르는_형식이면_옮기지_않는다() {
        // given / when
        int movedCount = admin.sql("select count(*) from public.member_profiles where user_id in (:never, :unknown)")
                .param("never", NEVER_SAVED).param("unknown", UNKNOWN_VERSION).query(Integer.class).single();

        // then
        assertThat(movedCount).isZero();
    }

    private static void saveMember(UUID userId, String metadata) {
        admin.sql("insert into public.members (user_id) values (:u)").param("u", userId).update();
        admin.sql("update auth.users set raw_user_meta_data = cast(:m as jsonb) where id = :u")
                .param("m", metadata).param("u", userId).update();
    }

    private static void migrateTo(String version) {
        Flyway.configure()
                .dataSource(postgres.getPostgresDatabase())
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .target(version)
                .load()
                .migrate();
    }
}
