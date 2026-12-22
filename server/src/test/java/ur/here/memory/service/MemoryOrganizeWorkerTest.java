package ur.here.memory.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class MemoryOrganizeWorkerTest {

    @Test
    void 정리_지시문을_고치면_버전도_올려야_한다() throws Exception {
        // given: context-merge-v1 지시문(Next와 같은 문장)의 지문
        String v1Fingerprint = "9861e1239481b73ddd5b6e68297744dc0d5527b7445fd27a3c8a989f6b6320b6";
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(MemoryOrganizeWorker.INSTRUCTIONS.getBytes(StandardCharsets.UTF_8));
        String fingerprint = HexFormat.of().formatHex(digest);

        // when / then: 지시문 파일이 바뀌었으면 PROMPT_VERSION을 올리고 이 지문도 새 값으로 바꾼다
        assertThat(MemoryOrganizeWorker.PROMPT_VERSION).isEqualTo("context-merge-v1");
        assertThat(fingerprint)
                .as("prompts/context-maintenance.md가 바뀌었어요. MemoryOrganizeWorker.PROMPT_VERSION을 올리고 이 테스트의 지문을 바꿔 주세요")
                .isEqualTo(v1Fingerprint);
    }
}
