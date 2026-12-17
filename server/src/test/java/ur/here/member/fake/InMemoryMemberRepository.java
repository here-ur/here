package ur.here.member.fake;

import java.util.Map;
import java.util.Optional;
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
    private volatile boolean failing;

    public void save(Member member) {
        members.put(member.getUserId(), member);
    }

    public void failNextLookups(boolean failing) {
        this.failing = failing;
    }

    public void clear() {
        members.clear();
        failing = false;
    }

    @Override
    public Optional<Member> findByUserId(UUID userId) {
        if (failing) {
            throw new BusinessException(ErrorCode.ACCOUNT_CHECK_FAILED);
        }
        return Optional.ofNullable(members.get(userId));
    }
}
