package ur.here.common.quota;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface RequestCountJpaRepository extends JpaRepository<RequestCount, RequestCount.Key> {

    // 회원 단위 advisory lock(트랜잭션 종료 시 해제). 같은 회원의 동시 요청이 횟수를 잘못 세지 않게 한다. Next와 같은 키
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtextextended(cast(:userId as text), 8))) l", nativeQuery = true)
    int lockMember(@Param("userId") UUID userId);

    List<RequestCount> findByUserIdAndResource(UUID userId, String resource);
}
