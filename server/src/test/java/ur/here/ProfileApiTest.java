package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.member.controller.port.MemberService;

/**
 * 프로필 API(/api/profile). 예전에 앱이 로그인 계정 정보에 저장하던 값을 그대로 저장하고 돌려준다.
 */
class ProfileApiTest extends ApiDbTest {

    private static final String PATH = "/api/profile";
    private static final String PROFILE = """
            {"companion":"나비","nickname":"민수","shape":"cloud","color":"lavender","voice":"marin","style":"sort",
             "accessory":"ribbon","concern":"just_talk","support":"none",
             "onboardingAnswers":{"lately":"조금 지쳤어요","concern":"그냥 이야기하고 싶어요",
             "want":"엉킨 생각을 같이 정리하고 싶어요","support":"지금은 없어요"}}""";

    @Autowired
    private MemberService memberService;

    @Test
    void 저장한_프로필을_그대로_돌려준다() {
        // given
        HttpResponse<String> saved = put(PATH, PROFILE);

        // when
        HttpResponse<String> response = get(PATH);

        // then
        assertThat(saved.statusCode()).isEqualTo(204);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertBody(response, "{\"saved\":true,\"profile\":" + PROFILE + "}");
    }

    @Test
    void 한_번도_저장하지_않았으면_저장한_적이_없다고_답한다() {
        assertBody(get(PATH), "{\"saved\":false,\"profile\":null}");
    }

    @Test
    void 처음부터_다시_만들려고_지운_것은_저장한_적이_없는_것과_다르게_답한다() {
        // given
        put(PATH, PROFILE);

        // when
        HttpResponse<String> response = delete(PATH);

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertBody(get(PATH), "{\"saved\":true,\"profile\":null}");
        assertThat(memberService.findProfileNames(userId)).isEmpty();
    }

    @Test
    void 다시_저장하면_보내지_않은_값은_지워진다() {
        // given
        put(PATH, PROFILE);

        // when
        put(PATH, "{\"companion\":\"호야\"}");

        // then
        assertBody(get(PATH), """
                {"saved":true,"profile":{"companion":"호야","nickname":"","shape":null,"color":null,"voice":null,"style":null,
                 "accessory":null,"concern":null,"support":null,"onboardingAnswers":{}}}""");
    }

    @Test
    void 저장한_이름은_대화와_리포트에서_바로_쓴다() {
        // given / when
        put(PATH, PROFILE);

        // then
        assertThat(memberService.findProfileNames(userId)).containsExactly("나비", "민수");
        assertThat(memberService.findCompanionProfile(userId).getCompanionName()).isEqualTo("나비");
    }

    @Test
    void 다른_회원의_프로필은_보이지도_바뀌지도_않는다() {
        // given
        putAs(otherUserId, PATH, "{\"companion\":\"다른 고양이\"}");

        // when
        HttpResponse<String> mine = get(PATH);
        put(PATH, "{\"userId\":\"" + otherUserId + "\",\"companion\":\"나비\"}");
        delete(PATH);

        // then
        assertBody(mine, "{\"saved\":false,\"profile\":null}");
        assertThat(memberService.findProfileNames(otherUserId)).containsExactly("다른 고양이");
    }

    @Test
    void 캐릭터_이름이_없으면_저장하지_않는다() {
        // given / when
        HttpResponse<String> response = put(PATH, "{\"companion\":\"  \",\"nickname\":\"민수\"}");

        // then
        assertThat(response.statusCode()).isEqualTo(400);
        assertBody(get(PATH), "{\"saved\":false,\"profile\":null}");
    }

    @Test
    void 이상한_값은_버리고_나머지만_저장한다() {
        // given / when
        HttpResponse<String> response = put(PATH, """
                {"companion":"나비<b>","nickname":"민\\n수","shape":"<script>","style":"unknown","color":"7",
                 "onboardingAnswers":{"lately":"없는 선택지"}}""");

        // then
        assertThat(response.statusCode()).isEqualTo(204);
        assertBody(get(PATH), """
                {"saved":true,"profile":{"companion":"나비b","nickname":"민수","shape":null,"color":null,"voice":null,"style":null,
                 "accessory":null,"concern":null,"support":null,"onboardingAnswers":{}}}""");
    }

    @Test
    void 형식이_틀린_본문은_저장하지_않는다() {
        // given / when / then
        assertThat(put(PATH, "").statusCode()).isEqualTo(400);
        assertThat(put(PATH, "[]").statusCode()).isEqualTo(400);
        assertThat(put(PATH, "{잘못된 JSON").statusCode()).isEqualTo(400);
        assertBody(get(PATH), "{\"saved\":false,\"profile\":null}");
    }

    @Test
    void 너무_큰_본문은_받지_않는다() {
        // given
        String longName = "가".repeat(10_000);

        // when
        HttpResponse<String> response = put(PATH, "{\"companion\":\"" + longName + "\"}");

        // then
        assertThat(response.statusCode()).isEqualTo(413);
        assertBody(get(PATH), "{\"saved\":false,\"profile\":null}");
    }

    @Test
    void 로그인하지_않으면_프로필을_볼_수_없다() {
        assertThat(getWithoutLogin(PATH).statusCode()).isEqualTo(401);
    }

    @Test
    void 프로필을_읽지_못하면_저장한_적이_없다고_하지_않고_503으로_답한다() {
        assertThat(getWhileTableIsMissing("member_profiles", PATH).statusCode()).isEqualTo(503);
    }
}
