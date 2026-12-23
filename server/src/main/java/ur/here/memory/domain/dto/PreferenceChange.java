package ur.here.memory.domain.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 말 한 줄에서 알아낸 선호 하나. 값이 없으면 그 항목을 지워 달라는 뜻이다.
 */
@Getter
@ToString
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PreferenceChange {

    private final PreferenceKey key;
    private final Optional<PreferenceValue> value;

    public static PreferenceChange to(PreferenceValue value) {
        return new PreferenceChange(value.getKey(), Optional.of(value));
    }

    public static PreferenceChange reset(PreferenceKey key) {
        return new PreferenceChange(key, Optional.empty());
    }

    /** DB에 암호화해 넣는 JSON. 지워 달라는 뜻이면 빈 객체다 */
    public String toPayload() {
        if (value.isEmpty()) {
            return "{}";
        }
        return "{\"" + key.getCode() + "\":\"" + value.get().getCode() + "\"}";
    }

    /** toPayload로 만든 JSON을 되돌린다. 이 항목에 허용된 값이 아니면 비어 있다 */
    public static Optional<PreferenceChange> fromPayload(PreferenceKey key, String payload) {
        List<PreferenceChange> allowedChanges = new ArrayList<>();
        PreferenceChange resetChange = reset(key);
        allowedChanges.add(resetChange);
        for (PreferenceValue preferenceValue : PreferenceValue.values()) {
            if (preferenceValue.getKey() == key) {
                PreferenceChange valueChange = to(preferenceValue);
                allowedChanges.add(valueChange);
            }
        }
        return allowedChanges.stream()
                .filter(change -> change.toPayload().equals(payload))
                .findFirst();
    }
}
