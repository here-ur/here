package ur.here.common.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 지시문 파일(src/main/resources/prompts/*.md)을 읽는다. 마크다운처럼 줄바꿈 한 번은 이어 쓰고(공백 하나), 빈 줄은 문단을 나눈다(줄바꿈 하나).
 * 그래서 파일은 한 문장씩 줄을 바꿔 적어도, AI에 보내는 글은 한 문단으로 이어진다.
 */
public final class PromptText {

    private PromptText() {
    }

    /** 지시문 파일을 읽는다. 없거나 비어 있으면 실패한다(지시문 없이 AI를 부르지 않게) */
    public static String load(String resourcePath) {
        String raw = read(resourcePath);
        String text = join(raw);
        if (text.isEmpty()) {
            throw new IllegalStateException("empty prompt: " + resourcePath);
        }
        return text;
    }

    /** 파일에 적힌 줄바꿈 그대로 읽는다. 제목과 목록이 있는 지시문에 쓴다 */
    public static String loadAsWritten(String resourcePath) {
        String raw = read(resourcePath);
        return raw.replace("\r\n", "\n").strip();
    }

    /** 문단 안의 줄은 공백으로, 문단 사이는 줄바꿈 하나로 잇는다 */
    static String join(String raw) {
        List<String> paragraphs = new ArrayList<>();
        StringBuilder currentParagraph = new StringBuilder();
        for (String line : raw.replace("\r\n", "\n").split("\n")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                addParagraph(paragraphs, currentParagraph);
                continue;
            }
            if (!currentParagraph.isEmpty()) {
                currentParagraph.append(' ');
            }
            currentParagraph.append(trimmed);
        }
        addParagraph(paragraphs, currentParagraph);
        return String.join("\n", paragraphs);
    }

    private static void addParagraph(List<String> paragraphs, StringBuilder currentParagraph) {
        if (!currentParagraph.isEmpty()) {
            paragraphs.add(currentParagraph.toString());
            currentParagraph.setLength(0);
        }
    }

    private static String read(String resourcePath) {
        ClassLoader classLoader = PromptText.class.getClassLoader();
        try (InputStream in = classLoader.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalStateException("prompt not found: " + resourcePath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
