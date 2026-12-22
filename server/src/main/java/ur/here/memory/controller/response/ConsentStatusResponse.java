package ur.here.memory.controller.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import ur.here.memory.domain.dto.ConsentStatusResult;

/**
 * GET /api/memory-consent 응답. 기억 기능이 꺼져 있으면 version이 빠진다.
 */
@Getter
@EqualsAndHashCode
@ToString
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConsentStatusResponse {

    private final boolean required;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final String version;

    public static ConsentStatusResponse from(ConsentStatusResult consentStatus) {
        return new ConsentStatusResponse(consentStatus.isRequired(), consentStatus.getVersion());
    }
}
