# DB 구조 변경(Flyway) 이미지. 서버 이미지와 같은 커밋의 마이그레이션 파일을 담는다.
# 홈서버가 배포할 때 관리자 계정으로 한 번 실행하고 끝난다(앱은 관리자 계정을 갖지 않음).
# Flyway 버전은 서버 테스트(build.gradle)의 Flyway와 맞춘다.
FROM flyway/flyway:12.4.0-alpine
COPY src/main/resources/db/migration /flyway/sql
