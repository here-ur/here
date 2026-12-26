package ur.here.auth.infrastructure.jpa;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ur.here.auth.domain.LoginAccount;

public interface LoginAccountJpaRepository extends JpaRepository<LoginAccount, UUID> {

    @Query("""
            select a from LoginAccount a
            join SocialIdentity i on i.userId = a.id
            where i.provider = :provider and i.providerId = :providerId""")
    Optional<LoginAccount> findBySocialIdentity(@Param("provider") String provider, @Param("providerId") String providerId);
}
