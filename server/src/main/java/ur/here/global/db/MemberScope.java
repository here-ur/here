package ur.here.global.db;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 회원 한 명의 권한으로 DB를 부른다. 트랜잭션 안에서만 권한이 바뀌고, 끝나면 연결은 원래(권한 없음)로 돌아간다.
 *
 * <p>DB 계정(here_api)은 스스로는 아무 권한이 없다. 여기서 authenticated 역할로 바꾸고 회원 ID를 넘겨야
 * RLS 규칙(본인 행만)과 auth.uid()가 적용된다. 안에서 쓰는 JPA·JdbcClient는 모두 같은 트랜잭션·연결을 쓴다.
 */
@Component
public class MemberScope {

    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;

    public MemberScope(JdbcClient jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    public <T> T asMember(UUID userId, Duration timeout, Supplier<T> work) {
        Objects.requireNonNull(userId, "userId");
        return transactions.execute(status -> {
            // set local: 이 트랜잭션에서만 유효하다. 연결이 풀로 돌아가도 다음 요청에 남지 않는다.
            jdbc.sql("set local role authenticated").update();
            jdbc.sql("select set_config('request.jwt.claims', :claims, true)")
                    .param("claims", "{\"sub\":\"" + userId + "\",\"role\":\"authenticated\"}")
                    .query().singleValue();
            jdbc.sql("select set_config('statement_timeout', :ms, true)")
                    .param("ms", String.valueOf(timeout.toMillis()))
                    .query().singleValue();
            return work.get();
        });
    }
}
