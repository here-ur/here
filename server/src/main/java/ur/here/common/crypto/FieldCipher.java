package ur.here.common.crypto;

import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * DB에 넣는 민감한 값(대화 원문, 기억 요약)의 암호화. 형식은 Next와 같아 같은 행을 서로 읽을 수 있다(docs/ENCRYPTION.md).
 * aad는 "<테이블>.<열>:<회원 ID>"로, 다른 회원·다른 용도로 옮긴 암호문은 풀리지 않는다.
 * 원문·암호문·키·aad는 로그에 남기지 않는다.
 */
public interface FieldCipher {

    /** 지금 키로 암호화한다(매번 새 무작위 IV) */
    EncryptedField encrypt(String plain, String aad);

    /** 키 버전에 맞는 키로 복호화한다. 키 버전 0은 암호화 전 평문이라 그대로 돌려준다 */
    String decrypt(String value, int keyVersion, String aad);

    /** 원문의 HMAC-SHA256(소문자 hex). 원문 없이 같은 내용인지 비교할 때 쓴다 */
    String contentHash(String plain);

    /** 키가 제대로 들어 있는지. 없으면 암호화가 필요한 작업을 시작하지 않는다 */
    boolean isConfigured();

    /** 키가 없으면 지금은 할 수 없다고 답한다 */
    default void requireConfigured() {
        if (!isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }
    }
}
