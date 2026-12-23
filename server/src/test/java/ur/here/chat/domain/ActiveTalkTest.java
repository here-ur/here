package ur.here.chat.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import ur.here.memory.domain.enums.MessageRole;

class ActiveTalkTest {

    private static final ChatMessage OLD = user("어제 회의가 길었어");
    private static final ChatMessage OLD_REPLY = ChatMessage.of(MessageRole.ASSISTANT, "얼마나 길었는데?");
    private static final ChatMessage LATEST = user("오늘은 산책했어");

    @Test
    void 네_시간_넘게_쉬었으면_앞선_대화는_지난_대화로_본다() {
        // given / when
        ActiveTalk activeTalk = ActiveTalk.split(List.of(OLD, OLD_REPLY, LATEST), OptionalLong.of(240));

        // then
        assertThat(activeTalk.getMessages()).containsExactly(LATEST);
        assertThat(activeTalk.getPreviousMessages()).containsExactly(OLD, OLD_REPLY);
    }

    @Test
    void 네_시간이_안_됐으면_이어지는_대화로_본다() {
        // given / when
        ActiveTalk activeTalk = ActiveTalk.split(List.of(OLD, OLD_REPLY, LATEST), OptionalLong.of(239));

        // then
        assertThat(activeTalk.getMessages()).containsExactly(OLD, OLD_REPLY, LATEST);
    }

    @Test
    void 숨소리를_받아_적은_말은_뺀다() {
        // given
        ChatMessage breath = user("(한숨)");

        // when
        ActiveTalk activeTalk = ActiveTalk.split(List.of(OLD, breath, LATEST), OptionalLong.empty());

        // then
        assertThat(activeTalk.getMessages()).containsExactly(OLD, LATEST);
    }

    @Test
    void 이번_대화에서_회원이_위기_표현을_했는지_알_수_있다() {
        // given
        ChatMessage crisis = user("죽고 싶어");

        // when
        ActiveTalk activeTalk = ActiveTalk.split(List.of(crisis, OLD_REPLY, LATEST), OptionalLong.empty());

        // then
        assertThat(activeTalk.hasCrisis()).isTrue();
    }

    @Test
    void 뭐_하냐는_가벼운_물음에는_앞선_대화_없이_답한다() {
        // given
        ChatMessage checkIn = user("뭐해?");

        // when
        ActiveTalk activeTalk = ActiveTalk.split(List.of(OLD, OLD_REPLY, checkIn), OptionalLong.empty());

        // then
        assertThat(activeTalk.messagesToAnswer()).containsExactly(checkIn);
    }

    private static ChatMessage user(String content) {
        return ChatMessage.of(MessageRole.USER, content);
    }
}
