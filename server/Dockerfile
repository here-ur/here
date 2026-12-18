# here 백엔드 이미지. Java 버전은 여기서만 고정한다(호스트에 깔린 Java와 무관).
# 버전을 바꾸면 docs/STACK_VERSIONS.md도 같이 고친다.

# 1) 빌드: JDK 21로 테스트 없이 실행 jar만 만든다(테스트는 CI에서 따로 돈다)
#    jar는 CPU 종류와 무관해서, 빌드하는 기계의 CPU 그대로 만든다(홈서버용 ARM 이미지도 에뮬레이션 없이 빠르게)
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar -x test

# 2) 실행: JRE만 담고 root가 아닌 사용자로 돈다
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 here
WORKDIR /app
# 로그 파일 폴더(홈서버에서는 볼륨을 붙여 재배포해도 남게). 앱 사용자가 쓸 수 있어야 한다
RUN mkdir -p /app/logs && chown here:here /app/logs
COPY --from=build /src/build/libs/server-0.0.1-SNAPSHOT.jar app.jar
USER here
# 메모리 상한은 docker compose(인프라 저장소)에서 컨테이너 단위로 준다. JVM은 그 비율만큼 쓴다.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
