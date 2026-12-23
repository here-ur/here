package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/**
 * 활동 기록 API(GET·POST /api/activity). 가짜 로그인 서버와 실제 Postgres로 확인한다. 오늘은 한국 날짜 2026-12-16이다.
 */
class ActivityApiTest extends MemoryApiDbTest {

    private static final String PATH = "/api/activity";
    private static final String EMPTY = "{\"days\":[],\"choices\":[],\"practices\":[]}";
    private static final String INVALID = "{\"error\":\"기록 형식을 확인해 주세요.\"}";
    private static final String SYNC_FAILED =
            "{\"error\":\"정원·라이브러리 기록을 동기화하지 못했어요. 다시 시도할게요.\"}";
    private static final String HOURS = Collections.nCopies(24, 0).toString();
    private static final long NOW_MS = NOW.toEpochMilli();

    @BeforeEach
    void agree() {
        insertConsent(userId, CONSENT_VERSION);
    }

    // ── 저장과 조회

    @Test
    void 기록이_없으면_빈_목록을_돌려준다() {
        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, EMPTY);
    }

    @Test
    void 보낸_기록을_저장하고_같은_모양으로_돌려준다() {
        // given
        String days = day("2026-12-14", 3, 2, "{\"회의\":2}", false);
        String choices = """
                {"kind":"mine","day":"2026-12-14","value":"rain","at":100},
                {"kind":"mine","day":"2026-12-15","value":null,"at":100},
                {"kind":"tried","day":"2026-12-14","value":1781000000000,"at":100}""";
        String practices = "{\"day\":\"2026-12-14\",\"id\":\"breath\",\"action\":\"done\"}";
        String activity = activity(days, choices, practices);

        // when
        HttpResponse<String> response = post(PATH, activity);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertBody(response, activity(days, """
                {"kind":"mine","day":"2026-12-14","value":"rain","at":100},
                {"kind":"tried","day":"2026-12-14","value":1781000000000,"at":100},
                {"kind":"mine","day":"2026-12-15","value":null,"at":100}""", practices));
        assertThat(get(PATH).body()).isEqualTo(response.body());
    }

    @Test
    void 다시_보낸_기록은_겹쳐_저장하지_않는다() {
        // given
        String activity = activity(day("2026-12-14", 3, 2, "{}", false),
                "{\"kind\":\"seed\",\"day\":\"2026-12-14\",\"value\":\"song\",\"at\":100}",
                "{\"day\":\"2026-12-14\",\"id\":\"walk\",\"action\":\"later\"}");
        HttpResponse<String> first = post(PATH, activity);

        // when
        HttpResponse<String> second = post(PATH, activity);

        // then
        assertThat(second.statusCode()).isEqualTo(200);
        assertThat(second.body()).isEqualTo(first.body());
    }

    @Test
    void 다른_기기에서_더_늦게_고른_값만_남긴다() {
        // given
        post(PATH, choice("mine", "2026-12-14", "\"rain\"", 200));

        // when
        post(PATH, choice("mine", "2026-12-14", "\"sunny\"", 100));
        HttpResponse<String> afterOlder = get(PATH);
        post(PATH, choice("mine", "2026-12-14", "\"cozy\"", 300));
        HttpResponse<String> afterNewer = get(PATH);

        // then
        assertThat(afterOlder.body()).contains("rain").doesNotContain("sunny");
        assertThat(afterNewer.body()).contains("cozy").doesNotContain("rain");
    }

    @Test
    void 표정_고르기_허락은_어느_날_골라도_한_줄로_저장한다() {
        // given
        post(PATH, choice("sky", "2026-12-14", "\"on\"", 100));

        // when
        HttpResponse<String> response = post(PATH, choice("sky", "2026-12-15", "\"off\"", 200));

        // then
        assertBody(response, choice("sky", "1970-01-01", "\"off\"", 200));
    }

    @Test
    void 보관_기간이_지난_날은_저장하지도_보여_주지도_않는다() {
        // given (365일 전은 2025-12-16)
        ADMIN.sql("insert into public.activity_days (user_id, day, stats) values (:u, '2025-12-15', cast(:s as jsonb))")
                .param("u", userId).param("s", day("2025-12-15", 1, 0, "{}", false)).update();
        String days = day("2025-12-14", 1, 0, "{}", false) + "," + day("2025-12-16", 1, 0, "{}", false);

        // when
        HttpResponse<String> response = post(PATH, activity(days, "", ""));

        // then
        assertThat(datesOf(response)).isEqualTo("[\"2025-12-16\"]");
    }

    // ── 대화 다시 세기

    @Test
    void 계정에_저장된_대화를_모두_세어_돌려준다() {
        // given (암호화 전에 저장된 대화와 암호화한 대화가 섞여 있다)
        ADMIN.sql("update auth.users set raw_user_meta_data = cast(:m as jsonb) where id = :u").param("u", userId)
                .param("m", "{\"here_profile_v1\":{\"profile\":{\"companion\":\"호야\",\"nickname\":\"찬준\"}}}").update();
        insertMessage(userId, "user", "산책 호야 찬준", Instant.parse("2026-12-15T03:00:00Z"));
        insertPlainMessages(userId, "산책 호야 찬준", Instant.parse("2026-12-15T03:01:00Z"), 1002);

        // when
        HttpResponse<String> response = get(PATH);

        // then
        JsonNode day = JSON_MAPPER.readTree(response.body()).path("days").path(0);
        assertThat(day.path("date").asString()).isEqualTo("2026-12-15");
        assertThat(day.path("said").asInt()).isEqualTo(1003);
        assertThat(day.path("words").toString()).isEqualTo("{\"산책\":1003}");
    }

    @Test
    void 기기에서_보낸_숫자가_더_크면_계정_대화로_다시_세어도_줄이지_않는다() {
        // given
        insertMessage(userId, "user", "산책", Instant.parse("2026-12-15T03:00:00Z"));
        String days = day("2026-12-15", 5, 5, "{\"회의\":4}", false);

        // when
        HttpResponse<String> response = post(PATH, activity(days, "", ""));

        // then
        assertBody(response, activity(days, "", ""));
    }

    @Test
    void 위기_표현이_있던_날은_자주_한_말을_비워서_저장한다() {
        // given
        insertMessage(userId, "user", "요즘 죽고 싶어", Instant.parse("2026-12-15T03:00:00Z"));

        // when
        HttpResponse<String> response = post(PATH, activity(day("2026-12-15", 5, 5, "{\"회의\":4}", false), "", ""));

        // then
        assertBody(response, activity(day("2026-12-15", 5, 5, "{}", true), "", ""));
    }

    @Test
    void 지난_조회_뒤로_바뀐_대화가_없으면_다시_세지_않는다() {
        // given (다시 세면 되살아나는 기록을 지워 둔다)
        insertMessage(userId, "user", "산책", Instant.parse("2026-12-15T03:00:00Z"));
        get(PATH);
        deleteActivityDays();

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertBody(response, EMPTY);
    }

    @Test
    void 새_대화가_저장되면_다음_조회에서_다시_센다() {
        // given
        insertMessage(userId, "user", "산책", Instant.parse("2026-12-15T03:00:00Z"));
        get(PATH);
        insertMessage(userId, "user", "산책", Instant.parse("2026-12-15T03:01:00Z"));

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(response.body()).contains("\"said\":2");
    }

    @Test
    void 이름을_바꾸면_다음_조회에서_다시_센다() {
        // given
        insertMessage(userId, "user", "산책 찬준", Instant.parse("2026-12-15T03:00:00Z"));
        get(PATH);
        deleteActivityDays();
        ADMIN.sql("update auth.users set raw_user_meta_data = cast(:m as jsonb) where id = :u").param("u", userId)
                .param("m", "{\"here_profile_v1\":{\"profile\":{\"nickname\":\"찬준\"}}}").update();

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(response.body()).contains("\"words\":{\"산책\":1}");
    }

    @Test
    void 대화를_세지_못했으면_다음_조회에서_다시_센다() {
        // given
        insertMessage(userId, "user", "산책", Instant.parse("2026-12-15T03:00:00Z"));
        HttpResponse<String> failed = getWhileTableIsMissing("activity_days", PATH);

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(failed.statusCode()).isEqualTo(503);
        assertThat(response.body()).contains("\"said\":1");
    }

    // ── 회원 구분

    @Test
    void 다른_회원의_기록은_보이지_않고_바뀌지_않는다() {
        // given
        String otherStats = day("2026-12-14", 9, 9, "{\"비밀\":3}", false);
        ADMIN.sql("insert into public.activity_days (user_id, day, stats) values (:u, '2026-12-14', cast(:s as jsonb))")
                .param("u", otherUserId).param("s", otherStats).update();
        insertMessage(otherUserId, "user", "다른 회원의 산책", Instant.parse("2026-12-15T03:00:00Z"));
        String mine = day("2026-12-14", 1, 1, "{}", false);
        String body = "{\"userId\":\"%s\",\"days\":[%s],\"choices\":[],\"practices\":[]}".formatted(otherUserId, mine);

        // when
        HttpResponse<String> response = post(PATH, body);

        // then
        assertBody(response, activity(mine, "", ""));
        assertThat(savedSaid(otherUserId)).isEqualTo(9);
        assertThat(savedSaid(userId)).isEqualTo(1);
    }

    // ── 거절

    @ParameterizedTest
    @ValueSource(strings = {
            "null", "[]", "{}",
            "{\"days\":[],\"choices\":[]}",
            "{\"days\":[{\"date\":\"2026-12-14\",\"said\":1}],\"choices\":[],\"practices\":[]}",
            "{\"days\":[],\"choices\":[{\"kind\":\"mine\",\"day\":\"2026-02-30\",\"value\":\"rain\",\"at\":1}],\"practices\":[]}",
            "{\"days\":[],\"choices\":[{\"kind\":\"mine\",\"day\":\"2026-12-14\",\"value\":\"none\",\"at\":1}],\"practices\":[]}",
            "{\"days\":[],\"choices\":[{\"kind\":\"seed\",\"day\":\"2026-12-14\",\"value\":null,\"at\":1}],\"practices\":[]}",
            "{\"days\":[],\"choices\":[{\"kind\":\"etc\",\"day\":\"2026-12-14\",\"value\":\"rain\",\"at\":1}],\"practices\":[]}",
            "{\"days\":[],\"choices\":[],\"practices\":[{\"day\":\"2026-12-14\",\"id\":\"run\",\"action\":\"done\"}]}"
    })
    void 형식이_다른_기록은_저장하지_않는다(String body) {
        // when
        HttpResponse<String> response = post(PATH, body);

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(response, INVALID);
    }

    @Test
    void 아직_오지_않은_날의_기록은_저장하지_않는다() {
        // when
        HttpResponse<String> response = post(PATH, activity(day("2026-12-17", 1, 0, "{}", false), "", ""));

        // then
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void 기기_시계가_5분_넘게_빠르면_고른_값을_저장하지_않는다() {
        // when
        HttpResponse<String> allowed = post(PATH, choice("mine", "2026-12-14", "\"rain\"", NOW_MS + 300_000));
        HttpResponse<String> rejected = post(PATH, choice("mine", "2026-12-14", "\"rain\"", NOW_MS + 300_001));

        // then
        assertThat(allowed.statusCode()).isEqualTo(200);
        assertThat(rejected.statusCode()).isEqualTo(400);
    }

    @Test
    void 대화_저장에_동의하지_않은_회원은_기록을_맞출_수_없다() {
        // given
        ADMIN.sql("delete from public.privacy_consents where user_id = :u").param("u", userId).update();
        insertConsent(userId, OLD_CONSENT_VERSION);

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertBody(response, "{\"error\":\"개인정보 이용 동의가 필요해요.\"}");
    }

    @Test
    void 기록을_저장하지_못하면_503으로_답한다() {
        // when
        HttpResponse<String> response = postWhileTableIsMissing("activity_days", PATH,
                activity(day("2026-12-14", 1, 0, "{}", false), "", ""));

        // then
        assertThat(response.statusCode()).isEqualTo(503);
        assertBody(response, SYNC_FAILED);
    }

    @Test
    void 동의를_철회하면_활동_기록도_지워진다() {
        // given
        insertPlainMessages(userId, "안녕", NOW, 1);
        get(PATH);

        // when
        HttpResponse<String> response = delete("/api/memory-consent");

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        int remaining = ADMIN.sql("select count(*) from public.activity_days where user_id = :u").param("u", userId)
                .query(Integer.class).single();
        assertThat(remaining).isZero();
    }

    @Test
    void 로그인하지_않으면_기록을_볼_수_없다() {
        // when / then
        assertThat(getWithoutLogin(PATH).statusCode()).isEqualTo(401);
    }

    private static String activity(String days, String choices, String practices) {
        return "{\"days\":[%s],\"choices\":[%s],\"practices\":[%s]}".formatted(days, choices, practices);
    }

    private static String choice(String kind, String day, String value, long at) {
        String choice = "{\"kind\":\"%s\",\"day\":\"%s\",\"value\":%s,\"at\":%d}".formatted(kind, day, value, at);
        return activity("", choice, "");
    }

    private static String day(String date, int said, int replies, String words, boolean crisis) {
        return "{\"date\":\"%s\",\"said\":%d,\"replies\":%d,\"hours\":%s,\"words\":%s,\"crisis\":%b}"
                .formatted(date, said, replies, HOURS, words, crisis);
    }

    private static String datesOf(HttpResponse<String> response) {
        JsonNode days = JSON_MAPPER.readTree(response.body()).path("days");
        return days.valueStream().map(day -> day.path("date")).toList().toString();
    }

    private void deleteActivityDays() {
        ADMIN.sql("delete from public.activity_days where user_id = :u").param("u", userId).update();
    }

    private static int savedSaid(UUID owner) {
        return ADMIN.sql("select (stats ->> 'said')::int from public.activity_days where user_id = :u")
                .param("u", owner).query(Integer.class).single();
    }

    /** 암호화를 적용하기 전에 저장된 대화(키 버전 0) */
    private static void insertPlainMessages(UUID owner, String content, Instant createdAt, int count) {
        UUID batchId = UUID.randomUUID();
        ADMIN.sql("insert into public.conversation_batches (user_id, id) values (:u, :id)")
                .param("u", owner).param("id", batchId).update();
        ADMIN.sql("""
                insert into public.conversation_messages (user_id, id, batch_id, role, content, created_at)
                select :u, gen_random_uuid(), :b, 'user', :c, :at from generate_series(1, :n)""")
                .param("u", owner).param("b", batchId).param("c", content)
                .param("at", Timestamp.from(createdAt)).param("n", count).update();
    }
}
