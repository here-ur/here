package ur.here.report.service;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ur.here.common.exception.BusinessException;
import ur.here.member.controller.port.MemberService;
import ur.here.memory.controller.port.ConversationService;
import ur.here.memory.domain.dto.HistoryMessageResult;
import ur.here.memory.domain.dto.KeptMessageStats;
import ur.here.report.controller.port.ActivitySyncService;
import ur.here.report.domain.DayStats;
import ur.here.report.domain.DayStatsCounter;
import ur.here.report.domain.dto.ActivityRequest;
import ur.here.report.domain.dto.ActivityResult;
import ur.here.report.domain.dto.RecountSource;

/**
 * 활동 기록 동기화 순서: 앱이 보낸 기록 저장 → 계정에 있는 대화를 다시 세어 합치기 → 합친 기록 돌려주기.
 * 대화 복호화와 단어 세기가 오래 걸릴 수 있어 트랜잭션 밖에서 하고, 저장만 ActivitySyncService에 위임한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ActivitySyncWorker {

    private final ActivitySyncService activitySyncService;
    private final ConversationService conversationService;
    private final MemberService memberService;
    private final Clock clock;

    /** 비동기 집계용 단일 스레드. 회원 여러 명을 동시에 집계해 DB 커넥션 풀을 다 쓰지 않게 한다 */
    private final ExecutorService recountExecutor =
            Executors.newSingleThreadExecutor(Thread.ofVirtual().name("activity-recount").factory());
    private final Set<UUID> waitingUserIds = ConcurrentHashMap.newKeySet();
    /** 회원별 마지막으로 성공한 집계의 기준. 메모리에만 두므로 서버를 재시작하면 첫 조회 때 다시 집계한다 */
    private final Map<UUID, RecountSource> lastSources = new ConcurrentHashMap<>();

    /** 앱이 보낸 기록을 저장하고, 대화까지 다시 센 최신 기록을 돌려준다 */
    public ActivityResult sync(UUID userId, ActivityRequest activityRequest) {
        activitySyncService.save(userId, activityRequest);
        RecountSource currentSource = findCurrentSource(userId);
        recount(userId, currentSource);
        return activitySyncService.findActivity(userId);
    }

    /** 최신 기록을 돌려준다. 앱이 1분마다 부르므로 지난 집계 뒤로 대화나 이름이 바뀌었을 때만 다시 집계한다 */
    public ActivityResult findRecounted(UUID userId) {
        RecountSource currentSource = findCurrentSource(userId);
        RecountSource lastSource = lastSources.get(userId);
        boolean changed = !currentSource.equals(lastSource);
        if (changed) {
            recount(userId, currentSource);
        }
        return activitySyncService.findActivity(userId);
    }

    /** 비동기로 다시 집계한다. 이미 큐에서 대기 중인 회원은 중복으로 넣지 않는다 */
    public void recountLater(UUID userId) {
        boolean added = waitingUserIds.add(userId);
        if (added) {
            recountExecutor.execute(() -> recountInBackground(userId));
        }
    }

    private void recountInBackground(UUID userId) {
        // 집계 중에 새 대화가 저장되면 다시 큐에 들어갈 수 있게 먼저 뺀다
        waitingUserIds.remove(userId);
        try {
            RecountSource currentSource = findCurrentSource(userId);
            recount(userId, currentSource);
        } catch (RuntimeException e) {
            log.warn("[활동 기록] 대화를 다시 세지 못함. 다음 저장이나 조회 때 다시 셈 cause={}", BusinessException.causeOf(e));
        }
    }

    private RecountSource findCurrentSource(UUID userId) {
        KeptMessageStats keptMessageStats = conversationService.findKeptMessageStats(userId);
        List<String> profileNames = memberService.findProfileNames(userId);
        return RecountSource.of(keptMessageStats, profileNames);
    }

    /**
     * 집계하고, 성공하면 그 기준을 남긴다. 실패하면 남기지 않아 다음 조회 때 다시 집계한다.
     * currentSource는 원문을 읽기 전에 구한 값이어야 한다. 그래야 집계 중에 저장된 대화를 다음 조회가 알아챈다.
     */
    private void recount(UUID userId, RecountSource currentSource) {
        List<String> profileNames = currentSource.getProfileNames();
        saveDayStats(userId, profileNames);
        lastSources.put(userId, currentSource);
    }

    private void saveDayStats(UUID userId, List<String> profileNames) {
        List<HistoryMessageResult> messages = conversationService.findKeptMessages(userId);
        if (messages.isEmpty()) {
            return;
        }
        List<DayStats> dayStatsList = DayStatsCounter.count(messages, profileNames);
        ActivityRequest countedDays = ActivityRequest.of(dayStatsList, List.of(), List.of(), clock.instant());
        activitySyncService.save(userId, countedDays);
    }

    @PreDestroy
    void stop() {
        recountExecutor.shutdownNow();
    }
}
