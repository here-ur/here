package ur.here.common.security;

import java.util.List;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 이 서버를 직접 부를 수 있는 화면 주소(CORS). 비어 있으면 다른 주소의 화면에서는 부를 수 없다.
 */
@Getter
@ConfigurationProperties("here.web")
public final class WebProperties {

    private final List<String> allowedOrigins;

    public WebProperties(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        for (String origin : this.allowedOrigins) {
            if (origin.contains("*")) {
                throw new IllegalArgumentException("here.web.allowed-origins: 주소를 하나씩 적어야 함(* 금지)");
            }
        }
    }
}
