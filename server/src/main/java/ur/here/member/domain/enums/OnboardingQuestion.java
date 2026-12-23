package ur.here.member.domain.enums;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 캐릭터 만나기의 질문. 글은 앱(src/lib/onboarding.ts)의 질문·선택지와 같아야 한다 */
@RequiredArgsConstructor
public enum OnboardingQuestion {

    LATELY("요즘 마음은 어때요?",
            List.of("그럭저럭 괜찮아요", "조금 지쳤어요", "많이 힘들어요", "잘 모르겠어요"),
            Map.of()),
    CONCERN("요즘 마음이 가장 많이 가는 건 뭐예요?",
            List.of("일·학업", "사람·관계", "나 자신", "건강·라이프스타일", "그냥 이야기하고 싶어요"),
            Map.of("work", "일·학업", "relationship", "사람·관계", "self", "나 자신", "life", "건강·라이프스타일",
                    "just_talk", "그냥 이야기하고 싶어요")),
    WANT("여기서 어떤 시간이 되면 좋겠어요?",
            List.of("털어놓고, 들어 주면 좋겠어요", "엉킨 생각을 같이 정리하고 싶어요", "가볍게 이야기 나누고 싶어요", "아직 모르겠어요"),
            Map.of()),
    SUPPORT("힘들 때 이야기할 수 있는 사람이 있어요?",
            List.of("있어요", "가끔 있어요", "지금은 없어요"),
            Map.of("has", "있어요", "sometimes", "가끔 있어요", "none", "지금은 없어요"));

    @Getter
    private final String text;
    private final List<String> options;
    /** 답을 글 대신 짧은 값으로만 저장하던 예전 계정용 */
    private final Map<String, String> optionsByOldCode;

    /** 저장된 답. 선택지에 없는 글이면 예전 계정의 짧은 값으로 찾는다 */
    public Optional<String> findAnswer(String savedAnswer, String oldCode) {
        if (savedAnswer != null && options.contains(savedAnswer)) {
            return Optional.of(savedAnswer);
        }
        if (oldCode == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(optionsByOldCode.get(oldCode));
    }
}
