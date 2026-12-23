package ur.here.memory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import ur.here.common.crypto.EncryptedField;
import ur.here.memory.domain.dto.PreferenceEvidence;
import ur.here.memory.domain.enums.PreferenceKey;

/**
 * 회원 한 명이 저장한 선호 근거 전부. 늦게 도착한 말이 더 나중에 한 말을 덮지 않게 한다.
 */
public final class MemberPreferences {

    /** 반응은 말한 날을 포함해 30일 동안만 본다 */
    private static final int FEEDBACK_DAYS = 30;
    /** 다른 날 두 번 같은 반응이어야 선호로 본다 */
    private static final int NEEDED_FEEDBACK = 2;

    private final Map<ConversationPreference.Key, ConversationPreference> preferences = new LinkedHashMap<>();
    /** DB에서 지울 행 */
    private final Map<ConversationPreference.Key, ConversationPreference> removedPreferences = new LinkedHashMap<>();

    private MemberPreferences(List<ConversationPreference> savedPreferences) {
        for (ConversationPreference savedPreference : savedPreferences) {
            preferences.put(savedPreference.getId(), savedPreference);
        }
    }

    public static MemberPreferences of(List<ConversationPreference> savedPreferences) {
        return new MemberPreferences(savedPreferences);
    }

    public boolean isEmpty() {
        return preferences.isEmpty();
    }

    /** 말에서 찾은 근거를 반영한다. 이미 더 나중에 한 말이 있으면 넘기고 false를 돌려준다 */
    public boolean learn(ConversationMessage message, PreferenceEvidence evidence, EncryptedField encryptedPreference) {
        PreferenceKey preferenceKey = evidence.getChange().getKey();
        ConversationPreference.Key id = ConversationPreference.keyOf(message, preferenceKey, evidence.getKind());
        MessagePosition position = MessagePosition.of(message.getMessageId(), message.getCreatedAt());
        ConversationPreference savedPreference = preferences.get(id);
        // 늦게 도착한 예전 말이 더 최근 선호를 덮지 않게 한다(직접 말한 설정 이전의 피드백도 무시)
        boolean alreadyNewer = savedPreference != null && !position.isAfter(savedPreference.getPosition());
        if (alreadyNewer || !isAfterExplicit(preferenceKey, position)) {
            return false;
        }

        ConversationPreference learnedPreference = put(id, savedPreference, message, evidence, encryptedPreference);
        // 직접 말한 설정이 생기면 그 전의 피드백은 지운다
        if (learnedPreference.isExplicit()) {
            removeFeedbackBefore(preferenceKey, position);
        }
        return true;
    }

    private ConversationPreference put(ConversationPreference.Key id, ConversationPreference savedPreference,
            ConversationMessage message, PreferenceEvidence evidence, EncryptedField encryptedPreference) {
        // 이번에 지우기로 한 행과 기본키가 같으면 그 행을 다시 쓴다
        ConversationPreference removedPreference = removedPreferences.remove(id);
        ConversationPreference reusable = savedPreference != null ? savedPreference : removedPreference;
        if (reusable != null) {
            reusable.replace(message, encryptedPreference);
            preferences.put(id, reusable);
            return reusable;
        }
        PreferenceKey preferenceKey = evidence.getChange().getKey();
        ConversationPreference newPreference =
                ConversationPreference.create(message, preferenceKey, evidence.getKind(), encryptedPreference);
        preferences.put(id, newPreference);
        return newPreference;
    }

    /** 직접 말한 설정은 그전까지의 반응보다 우선한다 */
    private void removeFeedbackBefore(PreferenceKey preferenceKey, MessagePosition explicitPosition) {
        for (ConversationPreference preference : List.copyOf(preferences.values())) {
            boolean feedback = preference.isAbout(preferenceKey) && !preference.isExplicit();
            if (!feedback || preference.getPosition().isAfter(explicitPosition)) {
                continue;
            }
            preferences.remove(preference.getId());
            if (!preference.isNew()) {
                removedPreferences.put(preference.getId(), preference);
            }
        }
    }

    /** 직접 말한 설정보다 나중에 한 말인지. 설정한 적이 없으면 true */
    public boolean isAfterExplicit(PreferenceKey preferenceKey, MessagePosition position) {
        Optional<ConversationPreference> explicitPreference = findExplicit(preferenceKey);
        return explicitPreference.isEmpty() || position.isAfter(explicitPreference.get().getPosition());
    }

    /** 직접 말한 설정 */
    public Optional<ConversationPreference> findExplicit(PreferenceKey preferenceKey) {
        for (ConversationPreference preference : preferences.values()) {
            if (preference.isAbout(preferenceKey) && preference.isExplicit()) {
                return Optional.of(preference);
            }
        }
        return Optional.empty();
    }

    /** 선호를 정할 최근 반응 두 개(서로 다른 날). 모자라면 비어 있다 */
    public List<ConversationPreference> findDecidingFeedback(PreferenceKey preferenceKey, Instant now) {
        LocalDate today = ConversationPreference.koreanDayOf(now);
        LocalDate firstDay = today.minusDays(FEEDBACK_DAYS - 1);
        List<ConversationPreference> recentFeedback = new ArrayList<>();
        for (ConversationPreference preference : preferences.values()) {
            boolean feedback = preference.isAbout(preferenceKey) && !preference.isExplicit() && preference.hasValue();
            if (!feedback) {
                continue;
            }
            LocalDate day = preference.getBucket();
            boolean recent = !day.isBefore(firstDay) && !day.isAfter(today);
            if (recent && isAfterExplicit(preferenceKey, preference.getPosition())) {
                recentFeedback.add(preference);
            }
        }
        if (recentFeedback.size() < NEEDED_FEEDBACK) {
            return List.of();
        }
        recentFeedback.sort(Comparator.comparing(ConversationPreference::getBucket).reversed());
        return List.copyOf(recentFeedback.subList(0, NEEDED_FEEDBACK));
    }

    public List<ConversationPreference> getPreferences() {
        return List.copyOf(preferences.values());
    }

    public List<ConversationPreference> getRemovedPreferences() {
        return List.copyOf(removedPreferences.values());
    }
}
