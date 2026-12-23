package ur.here.chat.service.context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.ConversationMode;
import ur.here.chat.domain.context.CompanionPrompt;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.PromptOptions;
import ur.here.chat.domain.context.RelatedMemory;
import ur.here.chat.domain.context.TurnCue;
import ur.here.chat.domain.context.TurnSelection;
import ur.here.common.ai.PromptSections;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.member.domain.enums.TalkStyle;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 이번 말에 맞는 문단과 자료를 골라 호야의 지시문을 만든다.
 */
@Component
@RequiredArgsConstructor
public class CompanionPromptBuilder {

    private static final int LIVE_RECENT_MESSAGES = 8;
    private static final int LIVE_MESSAGE_CHARS = 1000;

    private final JsonMapper jsonMapper;

    /** 글 답변과 통화 시작에 쓰는 지시문 */
    public CompanionPrompt build(CompanionProfile profile, ConversationContext context, PromptOptions options) {
        // 이번 턴에 넣을 자료와 신호를 먼저 고르고, 지시문의 플레이스홀더를 채운다
        TurnSelection turn = selectTurn(context, options);
        boolean voice = options.getMode() == ConversationMode.VOICE;
        PromptSections channel = voice ? CompanionPrompts.VOICE : CompanionPrompts.CHAT;

        Map<String, Object> persona = personaOf(profile, turn.getPreferences());
        List<Map<String, String>> memories = memoriesOf(turn);
        Map<String, Object> signals = signalsOf(turn, options);
        String history = historyOf(turn, options);
        String perspective = perspectiveOf(turn);
        String initiative = initiativeOf(turn);
        boolean checkIn = turn.isCasual() && !turn.isGreeting();
        String checkInText = checkIn ? "\n" + CompanionPrompts.HERE.get("가벼운 안부") : "";

        Map<String, String> values = new LinkedHashMap<>();
        values.put("here_name", profile.getCompanionName());
        values.put("delivery", channel.get("전달 방식"));
        values.put("user_persona", toJson(persona));
        values.put("retrieved_memories", toJson(memories));
        values.put("chat_summary", toJson(turn.getChatSummary()));
        values.put("history", history);
        values.put("app_signals", toJson(signals));
        values.put("tone_guidance", toJson(turn.getToneGuidance()));
        values.put("perspective", perspective);
        values.put("initiative", initiative);
        values.put("check_in", checkInText);

        String instructions = PromptSections.fill(CompanionPrompts.SYSTEM_PROMPT, values);
        Optional<String> reminder = findReminder(turn);
        return CompanionPrompt.of(instructions, reminder);
    }

    /** 통화 중 말이 바뀔 때마다 음성 AI에 넘기는 자료. 앱에 그대로 내려가는 JSON이라 이름과 순서를 바꾸지 않는다 */
    public Map<String, Object> liveTurnContext(ConversationContext context, List<ChatMessage> messages) {
        PromptOptions options = PromptOptions.builder()
                .mode(ConversationMode.VOICE)
                .recentMessages(messages)
                .build();
        TurnSelection turn = selectTurn(context, options);
        Map<String, Object> signals = signalsOf(turn, options);
        putIfTrue(signals, "serious", turn.isSerious());
        putIfTrue(signals, "skipped_question", turn.isPassed());
        putIfTrue(signals, "motive_discussed", turn.isMotive());
        putIfTrue(signals, "asks_experience", turn.isExperienceAsked());

        Map<String, Object> liveContext = new LinkedHashMap<>();
        if (!turn.getPreferences().isEmpty()) {
            Map<String, String> learnedPreferences = preferencesOf(turn.getPreferences());
            liveContext.put("learned_preferences", learnedPreferences);
        }
        List<Map<String, String>> memories = memoriesOf(turn);
        liveContext.put("retrieved_memories", memories);
        liveContext.put("chat_summary", turn.getChatSummary());
        liveContext.put("app_signals", signals);
        liveContext.put("tone_guidance", turn.getToneGuidance());
        int messageLimit = liveMessageLimit(turn);
        List<ChatMessage> relevantMessages = lastOf(messages, messageLimit);
        List<ChatMessage> shortMessages = relevantMessages.stream()
                .map(message -> message.keepLast(LIVE_MESSAGE_CHARS))
                .toList();
        List<Map<String, String>> recentMessages = messagesOf(shortMessages);
        liveContext.put("recent_messages", recentMessages);
        return liveContext;
    }

    /** 검색 결과로 답할 때 덧붙이는 지시. sourceRequested: 회원이 출처나 링크를 달라고 했는지 */
    public String searchReplyGuidance(boolean sourceRequested, ConversationMode mode) {
        if (sourceRequested) {
            return "\n" + CompanionPrompts.SEARCH.get("출처 요청");
        }
        String guidance = "\n" + CompanionPrompts.HERE.get("검색한 뒤 답할 때");
        if (mode == ConversationMode.VOICE) {
            return guidance;
        }
        return guidance + " " + CompanionPrompts.CHAT.get("검색 후 부연");
    }

    private static TurnSelection selectTurn(ConversationContext context, PromptOptions options) {
        boolean previousTalk = !options.getPreviousMessages().isEmpty();
        String latestUserText = options.findLatestUserText();
        return TurnSelection.of(context, latestUserText, previousTalk);
    }

    private static Map<String, Object> personaOf(CompanionProfile profile, LearnedPreferences preferences) {
        Map<String, Object> persona = new LinkedHashMap<>();
        boolean nameOmitted = preferences.find(PreferenceKey.ADDRESS).equals(Optional.of(PreferenceValue.OMIT));
        String nickname = profile.getNickname();
        if (!nameOmitted && !nickname.isEmpty()) {
            boolean sameName = nickname.equals(profile.getCompanionName());
            if (!sameName) {
                persona.put("preferred_name", nickname);
            }
            persona.put("preferred_name_note", CompanionPrompts.CONTEXT.get(sameName ? "호칭이 같을 때" : "사용자 호칭"));
        }
        profile.getTalkStyle().ifPresent(talkStyle -> {
            String styleHeading = headingOf(talkStyle);
            String styleText = CompanionPrompts.CONTEXT.get(styleHeading);
            persona.put("conversation_style", styleText + " " + CompanionPrompts.CONTEXT.get("기본 설정의 우선순위"));
        });
        List<Map<String, String>> answers = new ArrayList<>();
        profile.getAnswers().forEach((question, answerText) -> {
            Map<String, String> answer = new LinkedHashMap<>();
            answer.put("question", question.getText());
            answer.put("answer", answerText);
            answers.add(answer);
        });
        persona.put("onboarding_answers", answers);
        if (!preferences.isEmpty()) {
            Map<String, String> learnedPreferences = preferencesOf(preferences);
            persona.put("learned_preferences", learnedPreferences);
        }
        return persona;
    }

    private static String headingOf(TalkStyle talkStyle) {
        return switch (talkStyle) {
            case LISTEN -> "경청 방식";
            case SORT -> "정리 방식";
            case CHAT -> "수다 방식";
        };
    }

    private static Map<String, String> preferencesOf(LearnedPreferences preferences) {
        Map<String, String> codes = new LinkedHashMap<>();
        for (PreferenceKey key : PreferenceKey.values()) {
            Optional<PreferenceValue> value = preferences.find(key);
            value.ifPresent(preferenceValue -> codes.put(key.getCode(), preferenceValue.getCode()));
        }
        return codes;
    }

    private static List<Map<String, String>> memoriesOf(TurnSelection turn) {
        List<Map<String, String>> memories = new ArrayList<>();
        for (RelatedMemory relatedMemory : turn.getMemories()) {
            Map<String, String> memory = new LinkedHashMap<>();
            memory.put("summary", relatedMemory.getSummary());
            memory.put("at", relatedMemory.getAt().toString());
            memories.add(memory);
        }
        return memories;
    }

    private static List<Map<String, String>> messagesOf(List<ChatMessage> chatMessages) {
        List<Map<String, String>> messages = new ArrayList<>();
        for (ChatMessage chatMessage : chatMessages) {
            Map<String, String> message = new LinkedHashMap<>();
            message.put("role", chatMessage.isUser() ? "user" : "assistant");
            message.put("content", chatMessage.getContent());
            messages.add(message);
        }
        return messages;
    }

    private static Map<String, Object> signalsOf(TurnSelection turn, PromptOptions options) {
        Map<String, Object> signals = new LinkedHashMap<>();
        signals.put("conversation_mode", options.getMode().getCode());
        turn.getCue().ifPresent(cue -> signals.put("turn_cue", cue.getCode()));
        // 통화를 시작할 때는 아직 회원의 말이 없어, 농담해도 되는지를 정해 두지 않는다
        if (turn.isUserTurn()) {
            signals.put("playful_reply", turn.isWitty());
        }
        putIfPresent(signals, "open_detail", turn.getOpenDetail());
        putIfPresent(signals, "next_subject", turn.getNextSubject());
        putIfPresent(signals, "angle", turn.getAngle());
        putIfTrue(signals, "new_topic", turn.isNewTopic() && !turn.isCasual());
        putIfTrue(signals, "greeting_only", turn.isGreeting());
        OptionalLong minutes = options.getMinutesSincePrevious();
        minutes.ifPresent(value -> signals.put("minutes_since_previous_message", value));
        return signals;
    }

    private static void putIfPresent(Map<String, Object> signals, String name, String text) {
        if (!text.isEmpty()) {
            signals.put(name, text);
        }
    }

    private static void putIfTrue(Map<String, Object> signals, String name, boolean value) {
        if (value) {
            signals.put(name, true);
        }
    }

    private String historyOf(TurnSelection turn, PromptOptions options) {
        if (!options.getLiveHistory().isEmpty()) {
            return historyText("통화 전 기록", options.getLiveHistory());
        }
        if (turn.isRecall() && !turn.isHistorySkipped()) {
            return historyText("이전 대화", options.getPreviousMessages());
        }
        return "";
    }

    private String historyText(String heading, List<ChatMessage> messages) {
        List<Map<String, String>> messageMaps = messagesOf(messages);
        String messagesJson = toJson(messageMaps);
        return CompanionPrompts.CONTEXT.get(heading) + "\n" + messagesJson + "\n";
    }

    private static String perspectiveOf(TurnSelection turn) {
        boolean opinionUnneeded = turn.isCue(TurnCue.HOLDING) || turn.isCue(TurnCue.CLOSE)
                || turn.isCue(TurnCue.DECLINE) || turn.isCue(TurnCue.LISTEN);
        if (!turn.isUserTurn() || turn.isCasual() || opinionUnneeded) {
            return "";
        }
        return "\n" + CompanionPrompts.HERE.get(turn.isExperienceAsked() ? "경험을 물을 때" : "취향을 말할 때");
    }

    private static String initiativeOf(TurnSelection turn) {
        StringBuilder initiative = new StringBuilder();
        boolean guidanceSkipped = turn.isSpontaneous() || (turn.isSerious() && turn.isCue(TurnCue.DECLINE));
        if (!guidanceSkipped) {
            Optional<String> guidance = turn.getCue().flatMap(CompanionPromptBuilder::findGuidance);
            guidance.ifPresent(text -> initiative.append('\n').append(text));
        }
        if (turn.isPlain() && (turn.isPassed() || turn.isMotive())) {
            initiative.append('\n').append(CompanionPrompts.HERE.get("농담을 건넨 다음"));
        }
        if (turn.isSerious() && turn.isPassed()) {
            initiative.append('\n').append(CompanionPrompts.HERE.get("상대가 질문을 넘겼을 때"));
        }
        if (turn.isMotive()) {
            initiative.append('\n').append(CompanionPrompts.HERE.get("속뜻이 불분명할 때"));
        }
        return initiative.toString();
    }

    private static Optional<String> findGuidance(TurnCue cue) {
        String heading = switch (cue) {
            case STORY -> "이야기가 이어질 때";
            case DECLINE -> "화제를 거절할 때";
            case PRESS_AGREE -> "동의를 재촉할 때";
            case CLOSE, HOLDING -> "말을 멈출 때";
            case PIVOT -> "새 화제를 꺼낼 때";
            default -> null;
        };
        return Optional.ofNullable(heading).map(CompanionPrompts.HERE::get);
    }

    /** 여러 상황이 겹치면 앞의 것이 먼저다 */
    private static Optional<String> findReminder(TurnSelection turn) {
        String heading = null;
        if (turn.isSerious()) {
            heading = "힘든 기색이 있을 때";
        } else if (turn.isWitty()) {
            heading = turn.isSpontaneous() ? "먼저 한마디가 떠오를 때" : "가볍게 받아칠 때";
        } else if (turn.isPassed()) {
            heading = "상대가 질문을 넘겼을 때";
        } else if (turn.isCue(TurnCue.LISTEN)) {
            heading = "듣기만 원할 때";
        } else if (turn.isPlain() && !turn.isMotive()) {
            heading = "농담을 건넨 다음";
        } else if (turn.isCue(TurnCue.PERSPECTIVE)) {
            heading = "네 생각을 보탤 때";
        } else if (turn.isCue(TurnCue.STORY) || (turn.isCue(TurnCue.ENGAGED) && turn.isMotive())) {
            heading = "새 단서에 반응할 때";
        }
        return Optional.ofNullable(heading).map(CompanionPrompts.HERE::get);
    }

    /** 화제가 바뀌었으면 바뀐 뒤의 말만 넘긴다 */
    private static int liveMessageLimit(TurnSelection turn) {
        boolean latestOnly = turn.isCasual() || turn.isCue(TurnCue.PIVOT) || turn.isCue(TurnCue.DECLINE)
                || turn.isNewTopic();
        if (latestOnly) {
            return 1;
        }
        int activeTurns = turn.getActiveTurns();
        return activeTurns > 0 ? Math.min(LIVE_RECENT_MESSAGES, activeTurns) : LIVE_RECENT_MESSAGES;
    }

    private static List<ChatMessage> lastOf(List<ChatMessage> messages, int limit) {
        int start = Math.max(0, messages.size() - limit);
        return messages.subList(start, messages.size());
    }

    private String toJson(Object value) {
        return jsonMapper.writeValueAsString(value);
    }
}
