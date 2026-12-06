# 1단계: 빌드 (JDK + Gradle Wrapper)
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app

# 의존성 파일을 먼저 복사해 캐시를 살린다 (소스만 바뀌면 의존성 다운로드를 건너뜀)
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon > /dev/null

COPY src ./src
RUN ./gradlew bootJar --no-daemon

# 2단계: 실행 (JRE만, 이미지 크기 줄이기)
FROM eclipse-temurin:25-jre
WORKDIR /app

# root가 아닌 사용자로 실행
RUN useradd --system --create-home spring
USER spring

COPY --from=build /app/build/libs/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
