package ur.here.memory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원의 대화 요약(chat_context_state). 회원당 하나이고, 지금까지 대화의 최근 흐름을 계속 다시 쓴다(2,400자).
 * 다시 쓸 때마다 버전(revision)이 오른다. 정리 작업은 시작할 때 본 버전과 저장할 때 버전이 다르면 결과를 버린다.
 */
@Entity
@Table(name = "chat_context_state")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 전용
public class ChatContextState {

    /** 대화 요약 최대 글자 수(암호화 전) */
    public static final int MAX_SUMMARY_CHARS = 2400;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** 대화 요약(암호화됨). 키 버전 0이면 빈 값 또는 암호화 전 평문 */
    private String summary;

    private long revision;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "summary_key_version")
    private short summaryKeyVersion;

    /** 대화 요약을 다시 쓴다(암호화된 값). 버전이 하나 오른다 */
    public void rewrite(String encryptedSummary, int keyVersion, Instant now) {
        this.summary = encryptedSummary;
        this.summaryKeyVersion = (short) keyVersion;
        raiseRevision(now);
    }

    /** 요약은 그대로 두고 버전만 올린다. 이 회원의 대화 맥락을 예전 버전으로 읽은 곳이 다시 읽게 된다 */
    public void raiseRevision(Instant now) {
        this.revision = revision + 1;
        this.updatedAt = now;
    }
}
