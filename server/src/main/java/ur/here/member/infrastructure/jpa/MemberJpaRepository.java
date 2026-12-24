package ur.here.member.infrastructure.jpa;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import ur.here.member.domain.Member;

public interface MemberJpaRepository extends JpaRepository<Member, UUID> {

    // 로그인 확인용 조회(요청마다 불림). 읽기 전용, Next의 requireMember와 같은 5초 제한
    @Transactional(readOnly = true)
    @QueryHints(@QueryHint(name = "jakarta.persistence.query.timeout", value = "5000"))
    Optional<Member> findByUserId(UUID userId);

    // 탈퇴 확정: 로그인 계정(auth.users)에 차단 표시. 이미 차단 중인 계정은 그대로 둔다
    @Transactional
    @Modifying
    @Query(value = """
            update auth.users u
            set banned_until = :bannedUntil
            from public.members m
            where m.user_id = u.id
              and m.withdrawn_at <= :withdrawnBefore
              and (u.banned_until is null or u.banned_until <= :now)""", nativeQuery = true)
    int banWithdrawnBefore(@Param("withdrawnBefore") Instant withdrawnBefore, @Param("now") Instant now,
            @Param("bannedUntil") Instant bannedUntil);

    // 보관 기간이 끝난 탈퇴 회원: 로그인 계정을 지우면 회원과 회원 데이터가 외래키로 함께 지워진다
    @Transactional
    @Modifying
    @Query(value = """
            delete from auth.users u
            using public.members m
            where m.user_id = u.id
              and m.withdrawn_at <= :withdrawnBefore""", nativeQuery = true)
    int deleteWithdrawnBefore(@Param("withdrawnBefore") Instant withdrawnBefore);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Member> findWithLockByUserId(UUID userId);

    // 로그인 계정이 있고 차단되지 않았으며 카카오나 구글로 확인됐는지
    @Query(value = """
            select exists (
              select 1
              from auth.users u
              join auth.identities i on i.user_id = u.id
              where u.id = :userId
                and (u.banned_until is null or u.banned_until <= :now)
                and i.provider in ('google', 'kakao'))""", nativeQuery = true)
    boolean existsSocialAccount(@Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying
    @Query(value = """
            insert into public.members (user_id, joined_at)
            values (:userId, :joinedAt)
            on conflict (user_id) do nothing""", nativeQuery = true)
    int insertIfAbsent(@Param("userId") UUID userId, @Param("joinedAt") Instant joinedAt);
}
