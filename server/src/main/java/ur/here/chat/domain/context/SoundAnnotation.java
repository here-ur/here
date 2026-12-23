package ur.here.chat.domain.context;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 받아쓰기가 말 대신 남긴 소리 표시("[기침]", "(silence)") 찾기. 회원의 말이 아니므로 답하지 않는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SoundAnnotation {

    /** 받아쓰기가 도중에 끊기면 닫는 괄호가 없을 수 있다 */
    private static final Pattern ANNOTATION = Pattern.compile(
            "^[\\[（(【〈<]([^\\]）)】〉>\\[(（【〈<\\n]{1,64}?)[)）\\]】〉>]?[.!]?$");
    private static final Pattern WORD_BREAK = Pattern.compile("[\\s_-]+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Set<String> SOUNDS = Set.of(
            "lip smack", "lip smacks", "lip smacking", "lips smacking", "mouth noise", "click", "clicking",
            "breath", "breathing", "inhale", "exhale", "sigh", "sighs", "cough", "coughing", "coughs",
            "throat clearing", "clears throat", "sniff", "sniffing", "sneeze", "silence", "pause",
            "background noise", "background speech", "noise", "static", "wind", "rustling", "typing",
            "keyboard", "keyboard typing", "inaudible", "unintelligible", "music", "no speech",
            "입술 소리", "입맛 다시는 소리", "숨소리", "기침", "한숨", "침묵", "정적", "무음", "잡음", "소음", "배경 소음");

    public static boolean isOnly(String text) {
        Matcher annotation = ANNOTATION.matcher(text.strip());
        if (!annotation.matches()) {
            return false;
        }
        String lowerCased = annotation.group(1).toLowerCase(Locale.ROOT);
        String sound = WORD_BREAK.matcher(lowerCased).replaceAll(" ").strip();
        return SOUNDS.contains(sound);
    }
}
