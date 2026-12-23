package ur.here.chat.service.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

class CompanionPromptsTest {

    private static final Path SHARED_PROMPTS = Path.of("..", "prompts");

    @ParameterizedTest
    @ValueSource(strings = {"here.md", "channels/chat.md", "channels/voice.md", "channels/search.md", "channels/context.md"})
    void 서버의_대화_지시문은_저장소_루트의_원본과_같다(String fileName) throws IOException {
        // given: 원본이 아직 없는 브랜치에서는 비교하지 않는다
        Path original = SHARED_PROMPTS.resolve(fileName);
        assumeThat(original).exists();
        String originalText = Files.readString(original);

        // when
        ClassPathResource copy = new ClassPathResource("prompts/companion/" + fileName);
        String copiedText = copy.getContentAsString(StandardCharsets.UTF_8);

        // then
        assertThat(copiedText)
                .as("루트 prompts/%s가 바뀌었어요. server/src/main/resources/prompts/companion/에 그대로 복사해 주세요", fileName)
                .isEqualTo(originalText);
    }
}
