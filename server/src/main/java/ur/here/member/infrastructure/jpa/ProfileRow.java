package ur.here.member.infrastructure.jpa;

/** 로그인 계정에 저장된 프로필 조회 결과. 저장하지 않은 값은 null */
public interface ProfileRow {

    String getCompanion();

    String getNickname();

    String getStyle();

    String getLately();

    String getConcern();

    String getWant();

    String getSupport();

    /** 예전 계정이 답 대신 저장한 짧은 값 */
    String getConcernCode();

    String getSupportCode();
}
