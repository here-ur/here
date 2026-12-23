package ur.here.report.domain.dto;

import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import ur.here.memory.domain.dto.KeptMessageStats;

/**
 * 집계 결과를 정하는 값(대화, 자주 한 말에서 빼는 이름). 지난 집계 때와 같으면 다시 집계해도 결과가 같다.
 * 이름이 들어 있어 로그에 찍히지 않게 toString을 만들지 않는다.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class RecountSource {

    private final KeptMessageStats keptMessageStats;
    private final List<String> profileNames;

    public static RecountSource of(KeptMessageStats keptMessageStats, List<String> profileNames) {
        return new RecountSource(keptMessageStats, List.copyOf(profileNames));
    }
}
