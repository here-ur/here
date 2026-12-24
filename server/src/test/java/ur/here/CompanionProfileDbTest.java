package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.member.controller.port.MemberService;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.member.domain.enums.OnboardingQuestion;
import ur.here.member.domain.enums.TalkStyle;

/**
 * 회원이 캐릭터 만나기에서 정한 것 읽기. AI 지시문에 쓴다.
 */
class CompanionProfileDbTest extends ApiDbTest {

    @Autowired
    private MemberService memberService;

    @Test
    void 회원이_정한_이름과_대화_방식과_답을_읽는다() {
        // given
        ADMIN.sql("""
                insert into public.member_profiles (user_id, companion_name, nickname, talk_style, lately_answer, want_answer)
                values (:u, '나비', '민수', 'listen', '조금 지쳤어요', '없는 선택지')""").param("u", userId).update();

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
        ADMIN.sql("""
                insert into public.member_profiles (user_id, companion_name, concern_code, support_code)
                values (:u, '나비', 'work', 'none')""").param("u", userId).update();

        // when
        CompanionProfile profile = memberService.findCompanionProfile(userId);

        // then
        assertThat(profile.getAnswers())
                .containsEntry(OnboardingQuestion.CONCERN, "일·학업")
                .containsEntry(OnboardingQuestion.SUPPORT, "지금은 없어요");
    }

    @Test
    void 저장된_것이_없거나_처음부터_다시_만들려고_지웠으면_기본_이름만_쓴다() {
        // given
        ADMIN.sql("insert into public.member_profiles (user_id) values (:u)").param("u", userId).update();

        // when
        CompanionProfile reset = memberService.findCompanionProfile(userId);
        CompanionProfile nothingSaved = memberService.findCompanionProfile(otherUserId);

        // then
        assertThat(reset.getCompanionName()).isEqualTo("호야");
        assertThat(nothingSaved.getCompanionName()).isEqualTo("호야");
    }

    @Test
    void 다른_회원이_정한_것은_읽지_않는다() {
        // given
        ADMIN.sql("insert into public.member_profiles (user_id, companion_name, nickname) values (:u, '나비', '민수')")
                .param("u", otherUserId).update();

        // when
        CompanionProfile profile = memberService.findCompanionProfile(userId);

        // then
        assertThat(profile.getNickname()).isEmpty();
    }
}
