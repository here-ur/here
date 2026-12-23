package ur.here.memory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ur.here.common.crypto.EncryptedField;
import ur.here.common.exception.BusinessException;
import ur.here.common.crypto.TestCiphers;
import ur.here.memory.domain.dto.BatchMessage;
import ur.here.memory.domain.dto.EncryptedContent;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceKind;
import ur.here.memory.domain.enums.SummaryTable;

class MemoryCipherTest {

    private static final UUID USER_A = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID USER_B = UUID.fromString("00000000-0000-4000-8000-000000000002");

    private final MemoryCipher userA = MemoryCipher.of(TestCiphers.vectorKeys(), USER_A);

    @Test
    void Next가_저장한_대화_원문을_회원_기준으로_푼다() {
        // given: Next 테스트 벡터(회원 A의 대화 원문)
        String stored = "AAECAwQFBgcICQoLq5de8EBw7jtg2S9nJFVz1N6dCSSyah7Zv0bROHsm";

        // when / then
        assertThat(userA.decryptContent(stored, 1)).isEqualTo("안녕, 호야");
    }

    @Test
    void 배치_지문이_Next와_같다() {
        // given
        List<BatchMessage> batch = List.of(
                BatchMessage.of("m1", "user", "2026-11-26T00:00:00.000Z", "안녕"),
                BatchMessage.of("m2", "assistant", "2026-11-26T00:00:01.000Z", "…뭐야."));

        // when / then
        assertThat(userA.batchFingerprint(batch)).isEqualTo("5afc937f057f628c5b3542c2658fec4723fecdf51f613391c44a3762e0b61800");
    }

    @Test
    void 대화_원문을_암호화하면_해시도_함께_나온다() {
        // given / when
        EncryptedContent encrypted = userA.encryptContent("안녕, 호야");

        // then
        assertThat(encrypted.getHash()).isEqualTo("3f1f332dce0e12958c3c9d7d422ff172b4d8dced6a74db45ba7057b11fba81a6");
        assertThat(userA.decryptContent(encrypted.getContent(), encrypted.getKeyVersion())).isEqualTo("안녕, 호야");
    }

    @Test
    void 빈_요약은_암호화하지_않고_키_버전_0으로_둔다() {
        // given / when
        EncryptedField empty = userA.encryptSummary(SummaryTable.CHAT_CONTEXT_STATE, "");

        // then
        assertThat(empty.getValue()).isEmpty();
        assertThat(empty.getKeyVersion()).isZero();
        assertThat(userA.decryptSummary(SummaryTable.CHAT_CONTEXT_STATE, "", 0)).isEmpty();
    }

    @Test
    void 다른_표의_요약으로_옮기면_풀리지_않는다() {
        // given: 기억 요약으로 암호화
        EncryptedField memory = userA.encryptSummary(SummaryTable.CONVERSATION_MEMORIES, "산책을 좋아함");

        // when / then: 누적 대화 요약으로 풀려고 하면 실패
        assertThatThrownBy(() -> userA.decryptSummary(SummaryTable.CHAT_CONTEXT_STATE, memory.getValue(), memory.getKeyVersion()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 다른_회원_기준으로는_풀리지_않는다() {
        // given
        EncryptedField memory = userA.encryptSummary(SummaryTable.CONVERSATION_MEMORIES, "산책을 좋아함");
        MemoryCipher userB = MemoryCipher.of(TestCiphers.vectorKeys(), USER_B);

        // when / then
        assertThatThrownBy(() -> userB.decryptSummary(SummaryTable.CONVERSATION_MEMORIES, memory.getValue(), memory.getKeyVersion()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 선호를_암호화했다가_다시_푼다() {
        // given
        UUID sourceId = UUID.randomUUID();
        EncryptedField preference =
                userA.encryptPreference(PreferenceKey.SUPPORT, PreferenceKind.EXPLICIT, sourceId, "{}");

        // when
        String plain = userA.decryptPreference(PreferenceKey.SUPPORT, PreferenceKind.EXPLICIT, sourceId,
                preference.getValue(), preference.getKeyVersion());

        // then
        assertThat(plain).isEqualTo("{}");
    }

    @Test
    void 선호를_다른_항목이나_다른_말의_것으로_옮기면_풀리지_않는다() {
        // given
        UUID sourceId = UUID.randomUUID();
        EncryptedField preference =
                userA.encryptPreference(PreferenceKey.SUPPORT, PreferenceKind.EXPLICIT, sourceId, "{}");
        String value = preference.getValue();
        int keyVersion = preference.getKeyVersion();

        // when / then
        assertThatThrownBy(() -> userA.decryptPreference(
                PreferenceKey.SUGGESTIONS, PreferenceKind.EXPLICIT, sourceId, value, keyVersion))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> userA.decryptPreference(
                PreferenceKey.SUPPORT, PreferenceKind.FEEDBACK, sourceId, value, keyVersion))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> userA.decryptPreference(
                PreferenceKey.SUPPORT, PreferenceKind.EXPLICIT, UUID.randomUUID(), value, keyVersion))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 암호화되지_않은_선호는_받지_않는다() {
        // when / then
        assertThatThrownBy(() -> userA.decryptPreference(
                PreferenceKey.SUPPORT, PreferenceKind.EXPLICIT, UUID.randomUUID(), "{}", 0))
                .isInstanceOf(BusinessException.class);
    }
}
