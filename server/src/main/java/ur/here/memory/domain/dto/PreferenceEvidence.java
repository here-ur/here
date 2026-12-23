package ur.here.memory.domain.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import ur.here.memory.domain.PreferenceChangeParser;
import ur.here.memory.domain.PreferenceFeedbackParser;
import ur.here.memory.domain.enums.PreferenceKind;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 말 한 줄에서 찾은 선호의 근거: 직접 말한 설정이거나, 답변 방식에 대한 반응이다.
 */
@Getter
@ToString
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PreferenceEvidence {

    private final PreferenceKind kind;
    private final PreferenceChange change;

    public static List<PreferenceEvidence> findAll(String userText) {
        List<PreferenceEvidence> evidences = new ArrayList<>();
        for (PreferenceChange change : PreferenceChangeParser.parse(userText)) {
            evidences.add(new PreferenceEvidence(PreferenceKind.EXPLICIT, change));
        }
        for (PreferenceValue feedback : PreferenceFeedbackParser.parse(userText)) {
            PreferenceChange change = PreferenceChange.to(feedback);
            evidences.add(new PreferenceEvidence(PreferenceKind.FEEDBACK, change));
        }
        return evidences;
    }
}
