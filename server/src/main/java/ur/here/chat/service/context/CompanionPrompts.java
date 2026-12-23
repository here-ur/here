package ur.here.chat.service.context;

import java.util.List;
import java.util.Map;
import java.util.Set;
import ur.here.common.ai.PromptSections;

/**
 * 호야의 대화 지시문 원본. 글은 저장소 루트 prompts/의 사본이다(원본이 바뀌면 테스트가 알려 준다).
 */
public final class CompanionPrompts {

    public static final PromptSections HERE = PromptSections.load("prompts/companion/here.md",
            List.of("정체성", "성격", "대화 원칙", "말하는 방식", "실제로 보낼 한마디", "동의를 재촉할 때", "이야기가 이어질 때",
                    "네 생각을 보탤 때", "듣기만 원할 때", "새 단서에 반응할 때", "상대가 질문을 넘겼을 때", "속뜻이 불분명할 때",
                    "먼저 한마디가 떠오를 때", "가볍게 받아칠 때", "농담을 건넨 다음", "힘든 기색이 있을 때", "화제를 거절할 때",
                    "말을 멈출 때", "새 화제를 꺼낼 때", "가벼운 안부", "경험을 물을 때", "취향을 말할 때", "검색한 뒤 답할 때"),
            Map.of("정체성", Set.of("here_name")));
    public static final PromptSections CHAT = PromptSections.load("prompts/companion/channels/chat.md",
            List.of("전달 방식", "검색 후 부연"), Map.of());
    public static final PromptSections VOICE = PromptSections.load("prompts/companion/channels/voice.md",
            List.of("전달 방식", "오디오", "통화 중 맥락", "첫인사", "존댓말", "반말", "호칭 생략", "농담 생략", "놀림 생략",
                    "통화 시작 시 말투", "짧은 맞장구", "연속으로 짧게 답할 때", "경험에 답하는 말투", "한국어 음성 인식",
                    "온보딩 첫인사", "판단 정보가 없을 때", "자료 경계"),
            Map.of("온보딩 첫인사", Set.of("opening")));
    public static final PromptSections SEARCH = PromptSections.load("prompts/companion/channels/search.md",
            List.of("검색 도구", "출처 요청", "통화 중 위임", "통화 중 조회", "외부 서비스"), Map.of());
    public static final PromptSections CONTEXT = PromptSections.load("prompts/companion/channels/context.md",
            List.of("상황 신호", "개인화 자료", "통화 전 기록", "이전 대화", "경청 방식", "정리 방식", "수다 방식",
                    "호칭이 같을 때", "사용자 호칭", "기본 설정의 우선순위"),
            Map.of("개인화 자료", Set.of("user_persona", "retrieved_memories", "chat_summary", "history", "app_signals",
                    "tone_guidance")));

    /** 매번 보내는 지시문. 플레이스홀더는 CompanionPromptBuilder가 채운다 */
    public static final String SYSTEM_PROMPT = String.join("\n\n",
            HERE.get("정체성") + "\n" + HERE.get("성격"),
            HERE.get("대화 원칙"),
            "말하는 방식\n{{delivery}}\n" + HERE.get("말하는 방식"),
            CONTEXT.get("상황 신호"),
            CONTEXT.get("개인화 자료"),
            "실제로 보낼 한마디\n" + HERE.get("실제로 보낼 한마디") + "{{perspective}}{{initiative}}{{check_in}}");

    public static final String WEB_SEARCH_INSTRUCTIONS = "\n## 공개 정보 검색\n" + SEARCH.get("검색 도구");

    private CompanionPrompts() {
    }
}
