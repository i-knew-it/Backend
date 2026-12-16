# 운영 서버용 이미지. 비밀값은 넣지 않고 실행할 때 환경변수로 준다(.env.prod.example)
#   docker build -t iknewit-backend .
#   docker run -d --name iknewit --restart unless-stopped --env-file .env.prod -p 127.0.0.1:8080:8080 iknewit-backend
# 포트는 127.0.0.1에만 연다: 밖에서는 같은 서버의 HTTPS 프록시를 거쳐서만 들어오게 한다
# --restart: 메모리 부족 등으로 종료되면 Docker가 다시 켠다
# 멈출 때는 처리 중인 요청이 끝나도록 docker stop -t 40 (application-prod.yaml의 종료 대기 30초보다 길게)

FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
# 의존성은 자주 바뀌지 않으므로 소스보다 먼저 받아 캐시한다
COPY gradlew build.gradle settings.gradle ./
COPY gradle gradle
RUN sh ./gradlew dependencies --configuration runtimeClasspath --no-daemon -q > /dev/null
COPY src src
RUN sh ./gradlew bootJar --no-daemon -q \
 && java -Djarmode=tools -jar build/libs/iknewit-0.0.1-SNAPSHOT.jar extract --layers --destination extracted --application-filename app.jar

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --no-create-home --uid 10001 app
# 라이브러리와 우리 코드를 다른 층으로 나눠, 코드만 바뀌면 작은 층만 새로 받게 한다
COPY --from=build /app/extracted/dependencies/ ./
COPY --from=build /app/extracted/spring-boot-loader/ ./
COPY --from=build /app/extracted/snapshot-dependencies/ ./
COPY --from=build /app/extracted/application/ ./
# RDS 서버 인증서를 확인할 AWS CA(공개 인증서, 서울). 출처: https://truststore.pki.rds.amazonaws.com/ap-northeast-2/ap-northeast-2-bundle.pem
COPY --chmod=444 deploy/rds-ca-ap-northeast-2.pem ./rds-ca.pem
USER app
EXPOSE 8080
# 서버 메모리의 일부만 힙으로 쓴다(나머지는 스레드·메타스페이스 등). 메모리가 부족하면 멈춘 채로 있지 않고 종료한다(다시 켜는 것은 --restart)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "app.jar"]
