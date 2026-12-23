package ur.here.memory.domain;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import ur.here.memory.domain.dto.PreferenceChange;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 회원의 지금 대화 선호. 항목마다 값이 하나이거나 없다.
 */
@ToString
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LearnedPreferences {

    private static final LearnedPreferences EMPTY = new LearnedPreferences(new EnumMap<>(PreferenceKey.class));

    private final Map<PreferenceKey, PreferenceValue> values;

    public static LearnedPreferences empty() {
        return EMPTY;
    }

    public static LearnedPreferences of(Collection<PreferenceValue> preferenceValues) {
        Map<PreferenceKey, PreferenceValue> values = new EnumMap<>(PreferenceKey.class);
        for (PreferenceValue preferenceValue : preferenceValues) {
            values.put(preferenceValue.getKey(), preferenceValue);
        }
        return new LearnedPreferences(values);
    }

    public Optional<PreferenceValue> find(PreferenceKey key) {
        PreferenceValue preferenceValue = values.get(key);
        return Optional.ofNullable(preferenceValue);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** 새로 말한 선호를 반영한다. 지워 달라고 한 항목은 뺀다 */
    public LearnedPreferences apply(Collection<PreferenceChange> changes) {
        Map<PreferenceKey, PreferenceValue> changed = new EnumMap<>(values);
        for (PreferenceChange change : changes) {
            changed.remove(change.getKey());
            change.getValue().ifPresent(value -> changed.put(change.getKey(), value));
        }
        return new LearnedPreferences(changed);
    }

    /** 첫인사에서 지킬 항목만 남긴다 */
    public LearnedPreferences forOpening() {
        Map<PreferenceKey, PreferenceValue> openingValues = new EnumMap<>(values);
        openingValues.keySet().removeIf(key -> !key.isUsedInOpening());
        return new LearnedPreferences(openingValues);
    }
}
