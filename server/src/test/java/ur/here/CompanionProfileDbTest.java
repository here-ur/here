package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.member.controller.port.MemberService;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.member.domain.enums.OnboardingQuestion;
import ur.here.member.domain.enums.TalkStyle;

/**
 * 회원이 캐릭터 만나기에서 정한 것 읽기. 앱이 로그인 계정에 저장한 값을 쓴다.
 */
class CompanionProfileDbTest extends ApiDbTest {

    @Autowired
    private MemberService memberService;

    @Test
    void 회원이_정한_이름과_대화_방식과_답을_읽는다() {
        // given
        saveProfile(userId, """
                {"here_profile_v1":{"version":1,"profile":{"companion":"나비","nickname":"민수","style":"listen",
                 "onboardingAnswers":{"lately":"조금 지쳤어요","want":"없는 선택지"}}}}""");

        // when
        CompanionProfile profile = memberService.findCompanionProfile(userId);

        // then
        assertThat(profile.getCompanionName()).isEqualTo("나비");
        assertThat(profile.getNickname()).isEqualTo("민수");
        assertThat(profile.getTalkStyle()).contains(TalkStyle.LISTEN);
        assertThat(profile.getAnswers()).containsOnlyKeys(OnboardingQuestion.LATELY);
    }

    @Test
    void 예전_계정의_짧은_값도_선택한_답으로_읽는다() {
        // given
        saveProfile(userId, """
                {"here_profile_v1":{"version":1,"profile":{"companion":"나비","concern":"work","support":"none"}}}""");

        // when
        CompanionProfile profile = memberService.findCompanionProfile(userId);

        // then
        assertThat(profile.getAnswers())
                .containsEntry(OnboardingQuestion.CONCERN, "일·학업")
                .containsEntry(OnboardingQuestion.SUPPORT, "지금은 없어요");
    }

    @Test
    void 저장된_것이_없거나_모르는_형식이면_기본_이름만_쓴다() {
        // given
        saveProfile(userId, "{\"here_profile_v1\":{\"version\":2,\"profile\":{\"companion\":\"나비\"}}}");

        // when
        CompanionProfile unknownVersion = memberService.findCompanionProfile(userId);
        CompanionProfile nothingSaved = memberService.findCompanionProfile(otherUserId);

        // then
        assertThat(unknownVersion.getCompanionName()).isEqualTo("호야");
        assertThat(nothingSaved.getCompanionName()).isEqualTo("호야");
    }

    @Test
    void 다른_회원이_정한_것은_읽지_않는다() {
        // given
        saveProfile(otherUserId, "{\"here_profile_v1\":{\"version\":1,\"profile\":{\"companion\":\"나비\",\"nickname\":\"민수\"}}}");

        // when
        CompanionProfile profile = memberService.findCompanionProfile(userId);

        // then
        assertThat(profile.getNickname()).isEmpty();
    }

    private void saveProfile(UUID owner, String metadata) {
        ADMIN.sql("update auth.users set raw_user_meta_data = cast(:m as jsonb) where id = :u")
                .param("u", owner).param("m", metadata).update();
    }
}
