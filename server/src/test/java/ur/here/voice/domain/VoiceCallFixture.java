package ur.here.voice.domain;

import java.time.Instant;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;
import ur.here.voice.domain.enums.VoiceCallState;

/**
 * 테스트용 통화 만들기. 통화는 원래 통화 시작 API가 만든다(아직 Next에 있음).
 */
public final class VoiceCallFixture {

    private VoiceCallFixture() {
    }

    public static VoiceCall call(UUID userId, VoiceCallState state, Instant startedAt, Instant deadlineAt,
            boolean startConfirmed) {
        VoiceCall call = new VoiceCall();
        ReflectionTestUtils.setField(call, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(call, "userId", userId);
        ReflectionTestUtils.setField(call, "state", state);
        ReflectionTestUtils.setField(call, "providerSessionId", "sess_" + UUID.randomUUID().toString().substring(0, 8));
        ReflectionTestUtils.setField(call, "startedAt", startedAt);
        ReflectionTestUtils.setField(call, "deadlineAt", deadlineAt);
        ReflectionTestUtils.setField(call, "meteringStartConfirmed", startConfirmed);
        return call;
    }

    public static VoiceCall active(UUID userId, Instant startedAt, Instant deadlineAt) {
        return call(userId, VoiceCallState.ACTIVE, startedAt, deadlineAt, true);
    }

    public static VoiceCall endedCall(UUID userId, Instant startedAt, Instant endedAt) {
        VoiceCall call = call(userId, VoiceCallState.CLOSED, startedAt, endedAt, true);
        ReflectionTestUtils.setField(call, "endedAt", endedAt);
        return call;
    }

    /** 예약만 되고 생성 전인 통화(Next가 만든 행) */
    public static VoiceCall reserved(UUID userId, Instant expiresAt) {
        VoiceCall call = call(userId, VoiceCallState.RESERVED, null, null, false);
        ReflectionTestUtils.setField(call, "reservationExpiresAt", expiresAt);
        return call;
    }

    public static void closeElsewhere(VoiceCall call, Instant at) {
        ReflectionTestUtils.setField(call, "state", VoiceCallState.CLOSED);
        ReflectionTestUtils.setField(call, "endedAt", at);
    }
}
