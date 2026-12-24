package ur.here.report.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.report.controller.port.ActivitySyncService;
import ur.here.report.domain.ActivityChoice;
import ur.here.report.domain.ActivityDay;
import ur.here.report.domain.DayStats;
import ur.here.report.domain.PracticeEvent;
import ur.here.report.domain.dto.ActivityRequest;
import ur.here.report.domain.dto.ActivityResult;
import ur.here.report.domain.dto.ChoiceRequest;
import ur.here.report.domain.dto.PracticeRequest;
import ur.here.report.service.port.ActivityRepository;

/**
 * 활동 기록 합치기. 저장된 행을 종류마다 한 번에 조회해 비교한다(N+1 방지).
 */
@Service
@RequiredArgsConstructor
public class ActivitySyncServiceImpl implements ActivitySyncService {

    private final ActivityRepository activityRepository;
    private final MemoryConsentGate memoryConsentGate;
    private final Clock clock;

    /** 회원 락 → 동의 다시 확인 → 하루 숫자, 선택, 연습 순으로 저장 */
    @Override
    @Transactional
    public void save(UUID userId, ActivityRequest activityRequest) {
        activityRepository.lockMember(userId);
        // 동의 철회도 같은 락을 잡고 삭제한다. 락 안에서 다시 확인해, 철회로 지운 기록이 다시 저장되는 race condition을 막는다
        if (!memoryConsentGate.hasConversationConsent(userId)) {
            throw new BusinessException(ErrorCode.ACTIVITY_CONSENT_REQUIRED);
        }
        Instant now = clock.instant();
        saveDays(userId, activityRequest.getDays(), now);
        saveChoices(userId, activityRequest.getChoices(), now);
        savePracticeEvents(userId, activityRequest.getPractices(), now);
    }

    /** 이미 있는 날은 합치고, 없는 날은 새로 저장한다 */
    private void saveDays(UUID userId, List<DayStats> dayStatsList, Instant now) {
        if (dayStatsList.isEmpty()) {
            return;
        }
        Map<LocalDate, ActivityDay> activityDays = new HashMap<>();
        for (ActivityDay savedDay : findDays(userId, now)) {
            activityDays.put(savedDay.getDay(), savedDay);
        }
        List<ActivityDay> newDays = new ArrayList<>();
        for (DayStats dayStats : dayStatsList) {
            ActivityDay activityDay = activityDays.get(dayStats.getDate());
            if (activityDay != null) {
                activityDay.merge(dayStats, now);
                continue;
            }
            ActivityDay newDay = ActivityDay.create(userId, dayStats, now);
            activityDays.put(newDay.getDay(), newDay);
            newDays.add(newDay);
        }
        activityRepository.saveDays(newDays);
    }

    /** 이미 고른 값은 더 늦게 고른 것으로만 바꾼다 */
    private void saveChoices(UUID userId, List<ChoiceRequest> choiceRequests, Instant now) {
        if (choiceRequests.isEmpty()) {
            return;
        }
        Map<ActivityChoice.Key, ActivityChoice> activityChoices = new HashMap<>();
        for (ActivityChoice savedChoice : findChoices(userId, now)) {
            activityChoices.put(savedChoice.getId(), savedChoice);
        }
        List<ActivityChoice> newChoices = new ArrayList<>();
        for (ChoiceRequest choiceRequest : choiceRequests) {
            ActivityChoice receivedChoice = ActivityChoice.create(userId, choiceRequest);
            ActivityChoice activityChoice = activityChoices.get(receivedChoice.getId());
            if (activityChoice != null) {
                activityChoice.changeIfNewer(choiceRequest);
                continue;
            }
            activityChoices.put(receivedChoice.getId(), receivedChoice);
            newChoices.add(receivedChoice);
        }
        activityRepository.saveChoices(newChoices);
    }

    /** 아직 없는 연습 기록만 저장한다 */
    private void savePracticeEvents(UUID userId, List<PracticeRequest> practiceRequests, Instant now) {
        if (practiceRequests.isEmpty()) {
            return;
        }
        Set<PracticeEvent.Key> savedKeys = new HashSet<>();
        for (PracticeEvent savedEvent : findPracticeEvents(userId, now)) {
            savedKeys.add(savedEvent.getId());
        }
        List<PracticeEvent> newEvents = new ArrayList<>();
        for (PracticeRequest practiceRequest : practiceRequests) {
            PracticeEvent practiceEvent = PracticeEvent.create(userId, practiceRequest);
            boolean added = savedKeys.add(practiceEvent.getId());
            if (added) {
                newEvents.add(practiceEvent);
            }
        }
        activityRepository.savePracticeEvents(newEvents);
    }

    /** 보관 기간이 지났지만 아직 정리되지 않은 행은 빼고 돌려준다 */
    @Override
    @Transactional(readOnly = true)
    public ActivityResult findActivity(UUID userId) {
        Instant now = clock.instant();
        List<DayStats> dayStatsList = findDays(userId, now).stream()
                .map(ActivityDay::getStats)
                .toList();
        List<ActivityChoice> activityChoices = findChoices(userId, now);
        List<PracticeEvent> practiceEvents = findPracticeEvents(userId, now);
        return ActivityResult.of(dayStatsList, activityChoices, practiceEvents);
    }

    private List<ActivityDay> findDays(UUID userId, Instant now) {
        return activityRepository.findDaysFrom(userId, ActivityDay.expiredBefore(now));
    }

    private List<ActivityChoice> findChoices(UUID userId, Instant now) {
        LocalDate firstDay = ActivityDay.expiredBefore(now);
        return activityRepository.findChoicesFrom(userId, firstDay, ActivityDay.MOOD_CONSENT_CHOICE_KIND);
    }

    private List<PracticeEvent> findPracticeEvents(UUID userId, Instant now) {
        return activityRepository.findPracticeEventsFrom(userId, ActivityDay.expiredBefore(now));
    }
}
