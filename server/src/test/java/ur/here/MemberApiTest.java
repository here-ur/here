package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 회원 API(/api/member). 예전에 앱이 DB 함수로 직접 하던 일과 결과가 같아야 한다.
 */
class MemberApiTest extends ApiDbTest {

    private static final String MEMBER = "/api/member";
    private static final String WITHDRAWAL = "/api/member/withdrawal";
    private static final String BASICS = "/api/member/basics";
    private static final String DISPLAY_NAME = "/api/member/display-name";

    // ── 가입 확인

    @Test
    void 새_회원이면_성별과_생년월일을_물어야_한다고_답한다() {
        // given / when
        HttpResponse<String> response = get(MEMBER);

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"status\":\"member\",\"withdrawalDeadline\":null,\"basicsNeeded\":true}");
    }

    @Test
    void 이_기능_전에_가입한_회원에게는_성별과_생년월일을_묻지_않는다() {
        // given
        ADMIN.sql("update public.members set basics_required = false where user_id = :u").param("u", userId).update();

        // when
        HttpResponse<String> response = get(MEMBER);

        // then
        assertBody(response, "{\"status\":\"member\",\"withdrawalDeadline\":null,\"basicsNeeded\":false}");
    }

    @Test
    void 로그인만_하고_가입하지_않았으면_회원이_아니라고_답한다() {
        // given
        makeAccountOnly("kakao");

        // when
        HttpResponse<String> response = get(MEMBER);

        // then
        assertBody(response, "{\"status\":\"not_registered\",\"withdrawalDeadline\":null,\"basicsNeeded\":false}");
    }

    @Test
    void 탈퇴를_신청한_회원에게는_취소할_수_있는_때를_알려_준다() {
        // given
        setWithdrawnAt(NOW.minus(Duration.ofDays(1)));

        // when
        HttpResponse<String> response = get(MEMBER);

        // then
        assertBody(response, "{\"status\":\"withdrawal_pending\",\"withdrawalDeadline\":\"2026-12-22T03:00:00Z\",\"basicsNeeded\":true}");
    }

    @Test
    void 탈퇴를_신청하고_7일이_지났으면_탈퇴한_계정이라고_답한다() {
        // given
        setWithdrawnAt(NOW.minus(Duration.ofDays(7)));

        // when
        HttpResponse<String> response = get(MEMBER);

        // then
        assertBody(response, "{\"status\":\"withdrawn\",\"withdrawalDeadline\":null,\"basicsNeeded\":true}");
    }

    @Test
    void 로그인하지_않으면_회원_API를_쓸_수_없다() {
        assertThat(getWithoutLogin(MEMBER).statusCode()).isEqualTo(401);
        assertThat(postWithoutLogin(MEMBER, "{}").statusCode()).isEqualTo(401);
        assertThat(deleteWithoutLogin(MEMBER).statusCode()).isEqualTo(401);
        assertThat(deleteWithoutLogin(WITHDRAWAL).statusCode()).isEqualTo(401);
    }

    @Test
    void 회원_상태를_읽지_못하면_회원이_아니라고_하지_않고_503으로_답한다() {
        // given / when
        HttpResponse<String> response = getWhileTableIsMissing("members", MEMBER);

        // then
        assertThat(response.statusCode()).isEqualTo(503);
    }

    // ── 가입

    @Test
    void 카카오나_구글로_로그인한_계정은_회원이_된다() {
        // given
        makeAccountOnly("google");

        // when
        HttpResponse<String> response = post(MEMBER, "{}");

        // then
        assertBody(response, "{\"registered\":true}");
        assertThat(isMember(userId)).isTrue();
    }

    @Test
    void 이메일로만_만든_계정은_여기서_회원이_되지_않는다() {
        // given
        makeAccountOnly("email");

        // when
        HttpResponse<String> response = post(MEMBER, "{}");

        // then
        assertBody(response, "{\"registered\":false}");
        assertThat(isMember(userId)).isFalse();
    }

    @Test
    void 로그인이_막힌_계정은_회원이_되지_않는다() {
        // given
        makeAccountOnly("kakao");
        ADMIN.sql("update auth.users set banned_until = :at where id = :u")
                .param("at", Timestamp.from(NOW.plusSeconds(60))).param("u", userId).update();

        // when
        HttpResponse<String> response = post(MEMBER, "{}");

        // then
        assertBody(response, "{\"registered\":false}");
        assertThat(isMember(userId)).isFalse();
    }

    @Test
    void 이미_회원이면_다시_가입해도_정보가_그대로다() {
        // given
        put(BASICS, "{\"gender\":\"female\",\"birthDate\":\"1999-01-01\"}");

        // when
        HttpResponse<String> response = post(MEMBER, "{}");

        // then
        assertBody(response, "{\"registered\":true}");
        assertThat(basicsOf(userId)).isEqualTo("female 1999-01-01");
    }

    // ── 탈퇴와 취소

    @Test
    void 탈퇴하면_다른_API를_쓸_수_없고_다른_회원은_그대로다() {
        // given / when
        HttpResponse<String> response = delete(MEMBER);

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(get("/api/profile").statusCode()).isEqualTo(403);
        assertThat(withdrawnAtOf(userId)).isEqualTo(NOW);
        assertThat(withdrawnAtOf(otherUserId)).isNull();
    }

    @Test
    void 탈퇴를_다시_눌러도_처음_신청한_시각을_지킨다() {
        // given
        Instant firstRequest = NOW.minus(Duration.ofDays(3));
        setWithdrawnAt(firstRequest);

        // when
        HttpResponse<String> response = delete(MEMBER);

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(withdrawnAtOf(userId)).isEqualTo(firstRequest);
    }

    @Test
    void 유예기간_안에는_탈퇴를_취소하고_다시_쓸_수_있다() {
        // given
        setWithdrawnAt(NOW.minus(Duration.ofDays(6)));

        // when
        HttpResponse<String> response = delete(WITHDRAWAL);

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(get("/api/profile").statusCode()).isEqualTo(200);
    }

    @Test
    void 유예기간이_지나면_탈퇴를_취소할_수_없다() {
        // given
        setWithdrawnAt(NOW.minus(Duration.ofDays(7)));

        // when
        HttpResponse<String> response = delete(WITHDRAWAL);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(codeOf(response)).isEqualTo("expired");
        assertThat(withdrawnAtOf(userId)).isNotNull();
    }

    @Test
    void 탈퇴를_신청하지_않았으면_취소할_것이_없다고_답한다() {
        // given / when
        HttpResponse<String> response = delete(WITHDRAWAL);

        // then
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(codeOf(response)).isEqualTo("not_withdrawn");
    }

    @Test
    void 회원이_아니면_탈퇴할_수_없다() {
        // given
        makeAccountOnly("kakao");

        // when / then
        assertThat(delete(MEMBER).statusCode()).isEqualTo(403);
    }

    // ── 성별·생년월일

    @Test
    void 성별과_생년월일을_저장하면_다시_묻지_않는다() {
        // given / when
        HttpResponse<String> response = put(BASICS, "{\"gender\":\"undisclosed\",\"birthDate\":\"1999-01-01\"}");

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(basicsOf(userId)).isEqualTo("undisclosed 1999-01-01");
        assertBody(get(MEMBER), "{\"status\":\"member\",\"withdrawalDeadline\":null,\"basicsNeeded\":false}");
    }

    @Test
    void 본문에_다른_회원을_적어도_내_정보만_바뀐다() {
        // given
        String body = "{\"userId\":\"" + otherUserId + "\",\"gender\":\"male\",\"birthDate\":\"1999-01-01\"}";

        // when
        put(BASICS, body);

        // then
        assertThat(basicsOf(userId)).isEqualTo("male 1999-01-01");
        assertThat(basicsOf(otherUserId)).isEqualTo("- -");
    }

    @Test
    void 만_14세_미만이면_저장하지_않는다() {
        // given / when
        HttpResponse<String> response = put(BASICS, "{\"gender\":\"male\",\"birthDate\":\"2012-12-17\"}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(codeOf(response)).isEqualTo("under_14");
        assertThat(basicsOf(userId)).isEqualTo("- -");
    }

    @Test
    void 없는_날짜나_모르는_성별은_저장하지_않는다() {
        // given
        String missingDay = "{\"gender\":\"male\",\"birthDate\":\"1999-02-30\"}";
        String unknownGender = "{\"gender\":\"MALE\",\"birthDate\":\"1999-01-01\"}";

        // when / then
        assertThat(put(BASICS, missingDay).statusCode()).isEqualTo(400);
        assertThat(put(BASICS, unknownGender).statusCode()).isEqualTo(400);
        assertThat(put(BASICS, "{}").statusCode()).isEqualTo(400);
        assertThat(basicsOf(userId)).isEqualTo("- -");
    }

    @Test
    void 아직_오지_않은_생년월일은_저장하지_않는다() {
        // given / when
        HttpResponse<String> response = put(BASICS, "{\"gender\":\"male\",\"birthDate\":\"2027-01-01\"}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(codeOf(response)).isEqualTo("invalid");
        assertThat(basicsOf(userId)).isEqualTo("- -");
    }

    // ── 친구용 이름

    @Test
    void 이름을_보내지_않으면_지우지_않고_거절한다() {
        // given
        put(DISPLAY_NAME, "{\"name\":\"민수\"}");

        // when
        HttpResponse<String> response = put(DISPLAY_NAME, "{}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(displayNameOf(userId)).isEqualTo("민수");
    }

    @Test
    void 친구에게_보이는_이름을_바꾸고_비우면_지운다() {
        // given
        put(DISPLAY_NAME, "{\"name\":\" 민수 \"}");
        String changed = displayNameOf(userId);

        // when
        HttpResponse<String> response = put(DISPLAY_NAME, "{\"name\":\"  \"}");

        // then
        assertThat(changed).isEqualTo("민수");
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(displayNameOf(userId)).isNull();
        assertThat(displayNameOf(otherUserId)).isNull();
    }

    @Test
    void 스무_글자를_넘거나_줄바꿈이_있는_이름은_받지_않는다() {
        // given
        String tooLong = "{\"name\":\"" + "가".repeat(21) + "\"}";
        String withLineBreak = "{\"name\":\"민\\n수\"}";

        // when / then
        assertThat(put(DISPLAY_NAME, tooLong).statusCode()).isEqualTo(400);
        assertThat(put(DISPLAY_NAME, withLineBreak).statusCode()).isEqualTo(400);
        assertThat(displayNameOf(userId)).isNull();
    }

    /** 로그인 계정만 있고 회원은 아닌 상태로 만든다 */
    private void makeAccountOnly(String provider) {
        ADMIN.sql("delete from public.members where user_id = :u").param("u", userId).update();
        ADMIN.sql("insert into auth.identities (user_id, provider) values (:u, :p)")
                .param("u", userId).param("p", provider).update();
    }

    private void setWithdrawnAt(Instant at) {
        ADMIN.sql("update public.members set withdrawn_at = :at where user_id = :u")
                .param("at", Timestamp.from(at)).param("u", userId).update();
    }

    private static Instant withdrawnAtOf(UUID owner) {
        Timestamp at = (Timestamp) ADMIN.sql("select withdrawn_at from public.members where user_id = :u")
                .param("u", owner).query().singleRow().get("withdrawn_at");
        return at == null ? null : at.toInstant();
    }

    private static boolean isMember(UUID owner) {
        return ADMIN.sql("select count(*) from public.members where user_id = :u").param("u", owner)
                .query(Integer.class).single() == 1;
    }

    private static String basicsOf(UUID owner) {
        return ADMIN.sql("select coalesce(gender, '-') || ' ' || coalesce(birth_date::text, '-') from public.members where user_id = :u")
                .param("u", owner).query(String.class).single();
    }

    private static String displayNameOf(UUID owner) {
        return (String) ADMIN.sql("select nickname from public.members where user_id = :u").param("u", owner)
                .query().singleRow().get("nickname");
    }

    private static String codeOf(HttpResponse<String> response) {
        return JSON_MAPPER.readTree(response.body()).path("code").asString();
    }
}
