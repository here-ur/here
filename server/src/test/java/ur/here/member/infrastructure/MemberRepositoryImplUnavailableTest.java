package ur.here.member.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * DB가 꺼져 있어도 서버는 뜨고, 회원 조회는 "계정 상태를 확인하지 못했어요"(ACCOUNT_CHECK_FAILED)로 실패한다.
 */
@SpringBootTest(properties = {
        "HERE_AUTH_ISSUER=http://127.0.0.1:1/auth/v1",
        "HERE_DB_URL=jdbc:postgresql://127.0.0.1:1/none",
        "spring.datasource.hikari.connection-timeout=1000"})
class MemberRepositoryImplUnavailableTest {

    @Autowired
    private MemberRepositoryImpl repository;

    @Test
    void DB에_연결할_수_없으면_계정_확인_실패로_알린다() {
        // given / when / then
        assertThatThrownBy(() -> repository.findByUserId(UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_CHECK_FAILED));
    }
}
