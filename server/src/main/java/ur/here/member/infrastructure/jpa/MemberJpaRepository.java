package ur.here.member.infrastructure.jpa;

import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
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

    // 앱이 로그인 계정에 저장한 프로필(here_profile_v1)의 캐릭터 이름과 회원 이름
    @Query(value = """
            select profile_name.name
            from auth.users u
            cross join lateral (values
                (u.raw_user_meta_data -> 'here_profile_v1' -> 'profile' ->> 'companion'),
                (u.raw_user_meta_data -> 'here_profile_v1' -> 'profile' ->> 'nickname')) as profile_name(name)
            where u.id = :userId and profile_name.name <> ''""", nativeQuery = true)
    List<String> findProfileNames(@Param("userId") UUID userId);

    // 앱이 로그인 계정에 저장한 프로필(here_profile_v1). 아는 버전만 읽는다
    @Query(value = """
            select saved.profile ->> 'companion' as "companion",
                   saved.profile ->> 'nickname' as "nickname",
                   saved.profile ->> 'style' as "style",
                   saved.profile -> 'onboardingAnswers' ->> 'lately' as "lately",
                   saved.profile -> 'onboardingAnswers' ->> 'concern' as "concern",
                   saved.profile -> 'onboardingAnswers' ->> 'want' as "want",
                   saved.profile -> 'onboardingAnswers' ->> 'support' as "support",
                   saved.profile ->> 'concern' as "concernCode",
                   saved.profile ->> 'support' as "supportCode"
            from auth.users u
            cross join lateral (values (u.raw_user_meta_data -> 'here_profile_v1' -> 'profile')) as saved(profile)
            where u.id = :userId
              and u.raw_user_meta_data -> 'here_profile_v1' -> 'version' = cast('1' as jsonb)""", nativeQuery = true)
    Optional<ProfileRow> findProfile(@Param("userId") UUID userId);
}
