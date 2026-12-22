package ur.here.voice.controller.response;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import ur.here.voice.domain.dto.UsagePeriodResult;
import ur.here.voice.domain.dto.VoiceQuotaResult;

/**
 * GET /api/quota 응답. 화면이 쓰는 것은 voice뿐이고, chat·realtime·reset_at은 앱이 형식을 검사해서 같은 모양으로 남긴다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public final class QuotaResponse {

    private final CountQuota chat;
    private final CountQuota realtime;
    /** realtime의 하루가 바뀌는 시각(UTC 0시, 초). 음성 시간의 하루는 한국 날짜라 voice 안에 따로 있다 */
    private final long resetAt;
    private final VoiceQuota voice;

    public static QuotaResponse from(VoiceQuotaResult quota) {
        Instant nextUtcDay = quota.getCheckedAt().truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);
        VoiceQuota voice = VoiceQuota.from(quota);
        return new QuotaResponse(CountQuota.UNLIMITED_CHAT, CountQuota.UNLIMITED_REALTIME,
                nextUtcDay.getEpochSecond(), voice);
    }

    /** 횟수 한도. 글 대화와 음성 시작 횟수 모두 하루 한도가 없어 늘 같은 값이다 */
    @Getter
    @EqualsAndHashCode
    @ToString
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class CountQuota {

        private static final CountQuota UNLIMITED_CHAT = new CountQuota(null, 0);
        /** 앱이 realtime의 limit은 숫자여야 받아들여서, Next처럼 가장 큰 정수로 답한다 */
        private static final CountQuota UNLIMITED_REALTIME = new CountQuota(Integer.MAX_VALUE, 0);

        private final Integer limit;
        private final int used;
    }

    @Getter
    @EqualsAndHashCode
    @ToString
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public static final class VoiceQuota {

        private final long callLimitSeconds;
        private final boolean activeCall;
        private final Period day;
        private final Period month;

        private static VoiceQuota from(VoiceQuotaResult quota) {
            Duration perCallLimit = quota.getPerCallLimit();
            Period day = Period.from(quota.getDay());
            Period month = Period.from(quota.getMonth());
            return new VoiceQuota(perCallLimit.toSeconds(), quota.isActiveCall(), day, month);
        }
    }

    @Getter
    @EqualsAndHashCode
    @ToString
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public static final class Period {

        private final long limitSeconds;
        private final double usedSeconds;
        private final long resetAt;

        private static Period from(UsagePeriodResult period) {
            Duration limit = period.getLimit();
            Instant resetAt = period.getResetAt();
            return new Period(limit.toSeconds(), period.getUsedSeconds(), resetAt.getEpochSecond());
        }
    }
}
