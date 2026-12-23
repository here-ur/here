package ur.here.common.jpa;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

/**
 * PK를 DB가 생성하지 않는 엔티티의 부모. isNew()로 신규 여부를 알려 줘서 save()가 merge(select 후 저장) 대신 persist(바로 insert)를 하게 한다.
 * 새로 만든 객체의 PK가 이미 DB에 있으면 덮어쓰지 않고 PK 제약 위반으로 실패한다.
 */
@MappedSuperclass
public abstract class AssignedIdEntity<K> implements Persistable<K> {

    @Transient
    private boolean saved;

    @Override
    public boolean isNew() {
        return !saved;
    }

    @PostLoad
    @PostPersist
    void markSaved() {
        saved = true;
    }
}
