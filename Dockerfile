# 1. 빌드 단계: JDK 로 실행 가능한 jar(bootJar)를 만든다.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app

# 소스보다 먼저 빌드 설정만 복사해서, 소스만 바뀌면 의존성 다운로드 레이어를 재사용한다.
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

COPY src src
RUN ./gradlew --no-daemon bootJar -x test \
    # build/libs 에는 실행 불가능한 *-plain.jar 도 생기므로 제외하고 하나만 고른다.
    && find build/libs -name '*.jar' ! -name '*-plain.jar' -exec cp {} app.jar \;

# 2. 실행 단계: JRE 에 jar 만 복사해서 이미지를 작게 유지한다.
FROM eclipse-temurin:17-jre
WORKDIR /app

# 웹 서버와 docker exec로 실행하는 마스터 명령이 같은 UTC 기준으로 JDBC를 사용한다.
ENV TZ=UTC

# root 로 실행하지 않는다.
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /app/app.jar app.jar
USER app

EXPOSE 8080

# 작은 서버에서 컨테이너 메모리 한도 안에서 힙을 쓰도록 비율로 제한한다.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
