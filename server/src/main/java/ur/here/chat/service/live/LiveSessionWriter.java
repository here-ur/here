package ur.here.chat.service.live;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ur.here.chat.domain.ConversationMode;
import ur.here.chat.domain.context.CompanionPrompt;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.context.PromptOptions;
import ur.here.chat.domain.live.LiveStartup;
import ur.here.chat.service.context.CompanionPromptBuilder;
import ur.here.chat.service.context.CompanionPrompts;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;
import ur.here.voice.domain.dto.LiveSessionRequest;

/**
 * 음성 모델이 통화 내내 지킬 지시문과 첫인사 지시를 쓴다. 앱은 지시문·모델·도구를 정하지 못한다.
 */
@Component
@RequiredArgsConstructor
public class LiveSessionWriter {

    private final CompanionPromptBuilder companionPromptBuilder;

    /** sdpOffer와 dataChannelId는 앱이 보낸 값이고 나머지는 서버가 쓴다 */
    public LiveSessionRequest write(CompanionProfile profile, LiveStartup startup, String sdpOffer,
            Optional<Integer> dataChannelId) {
        ConversationContext context = startup.getContext();
        List<String> styleLines = styleLines(context.getPreferences());
        PromptOptions promptOptions = PromptOptions.builder()
                .mode(ConversationMode.VOICE)
                .liveHistory(startup.getRecentMessages())
                .build();
        CompanionPrompt companionPrompt = companionPromptBuilder.build(profile, context, promptOptions);
        String instructions = instructions(companionPrompt, styleLines);
        String openingText = openingText(styleLines);
        return LiveSessionRequest.builder()
                .instructions(instructions)
                .openingText(openingText)
                .sdpOffer(sdpOffer)
                .dataChannelId(dataChannelId)
                .build();
    }

    private static String instructions(CompanionPrompt companionPrompt, List<String> styleLines) {
        List<String> parts = new ArrayList<>();
        parts.add(companionPrompt.joined());
        parts.add(CompanionPrompts.VOICE.get("오디오"));
        parts.add(CompanionPrompts.VOICE.get("통화 중 맥락"));
        parts.add(CompanionPrompts.VOICE.get("짧은 맞장구"));
        parts.add(CompanionPrompts.VOICE.get("연속으로 짧게 답할 때"));
        if (!styleLines.isEmpty()) {
            parts.add(CompanionPrompts.VOICE.get("통화 시작 시 말투"));
            parts.addAll(styleLines);
        }
        parts.add(CompanionPrompts.SEARCH.get("통화 중 위임"));
        return String.join("\n", parts);
    }

    private static String openingText(List<String> styleLines) {
        List<String> parts = new ArrayList<>();
        parts.add(CompanionPrompts.VOICE.get("첫인사"));
        parts.addAll(styleLines);
        return String.join("\n", parts);
    }

    /** 첫마디부터 지킬 선호만 고른다: 말투, 호칭, 농담 */
    private static List<String> styleLines(LearnedPreferences preferences) {
        List<String> lines = new ArrayList<>();
        addLineIf(lines, preferences, PreferenceValue.POLITE, "존댓말");
        addLineIf(lines, preferences, PreferenceValue.CASUAL, "반말");
        addLineIf(lines, preferences, PreferenceValue.OMIT, "호칭 생략");
        addLineIf(lines, preferences, PreferenceValue.OFF, "농담 생략");
        addLineIf(lines, preferences, PreferenceValue.NO_TEASING, "놀림 생략");
        return lines;
    }

    private static void addLineIf(List<String> lines, LearnedPreferences preferences, PreferenceValue value,
            String heading) {
        PreferenceKey preferenceKey = value.getKey();
        Optional<PreferenceValue> learnedValue = preferences.find(preferenceKey);
        if (learnedValue.equals(Optional.of(value))) {
            lines.add(CompanionPrompts.VOICE.get(heading));
        }
    }
}
