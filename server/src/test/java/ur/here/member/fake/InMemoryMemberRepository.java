package ur.here.member.fake;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.domain.Member;
import ur.here.member.service.port.MemberRepository;

/**
 * MemberRepository의 인메모리 Fake. 회원을 직접 넣고, 조회 실패도 흉내 낼 수 있다.
 */
public final class InMemoryMemberRepository implements MemberRepository {

    private final Map<UUID, Member> members = new ConcurrentHashMap<>();
    /** 로그인 계정의 차단 기한(auth.users.banned_until) */
    private final Map<UUID, Instant> bannedUntil = new ConcurrentHashMap<>();
    /** 카카오·구글로 확인된 로그인 계정 */
    private final Set<UUID> socialAccounts = ConcurrentHashMap.newKeySet();
    private volatile boolean failing;

    public void save(Member member) {
        members.put(member.getUserId(), member);
    }

    public void failNextLookups(boolean failing) {
        this.failing = failing;
    }

    public void clear() {
        members.clear();
        bannedUntil.clear();
        socialAccounts.clear();
        failing = false;
    }

    public Instant bannedUntilOf(UUID userId) {
        return bannedUntil.get(userId);
    }

    @Override
    public Optional<Member> findByUserId(UUID userId) {
        if (failing) {
            throw new BusinessException(ErrorCode.ACCOUNT_CHECK_FAILED);
        }
        return Optional.ofNullable(members.get(userId));
    }

    @Override
    public int banWithdrawnBefore(Instant withdrawnBefore, Instant now, Instant until) {
        List<UUID> targets = members.values().stream()
                .filter(member -> isWithdrawnAtOrBefore(member, withdrawnBefore))
                .map(Member::getUserId)
                .filter(userId -> isNotBanned(userId, now))
                .toList();
        targets.forEach(userId -> bannedUntil.put(userId, until));
        return targets.size();
    }

    @Override
    public int deleteWithdrawnBefore(Instant withdrawnBefore) {
        List<UUID> targets = members.values().stream()
                .filter(member -> isWithdrawnAtOrBefore(member, withdrawnBefore))
                .map(Member::getUserId)
                .toList();
        targets.forEach(members::remove);
        targets.forEach(bannedUntil::remove);
        return targets.size();
    }

    private static boolean isWithdrawnAtOrBefore(Member member, Instant cutoff) {
        Instant withdrawnAt = member.getWithdrawnAt();
        return withdrawnAt != null && !withdrawnAt.isAfter(cutoff);
    }

    private boolean isNotBanned(UUID userId, Instant now) {
        Instant until = bannedUntil.get(userId);
        return until == null || !until.isAfter(now);
    }

    @Override
    public Optional<Member> findWithLockByUserId(UUID userId) {
        return findByUserId(userId);
    }

    @Override
    public boolean existsSocialAccount(UUID userId, Instant now) {
        return socialAccounts.contains(userId) && isNotBanned(userId, now);
    }

    @Override
    public void saveIfAbsent(UUID userId, Instant joinedAt) {
        members.putIfAbsent(userId, Member.of(userId));
    }

    public void saveSocialAccount(UUID userId) {
        socialAccounts.add(userId);
    }
}
