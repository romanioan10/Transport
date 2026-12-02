# Build a service independently from the repository root:
# docker build --build-arg SERVICE=identity-service -t transport/identity-service .
FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG SERVICE
WORKDIR /workspace
COPY pom.xml .
COPY ${SERVICE}/pom.xml ${SERVICE}/pom.xml
COPY ${SERVICE}/src ${SERVICE}/src
RUN mvn -B -f ${SERVICE}/pom.xml clean verify
RUN cp ${SERVICE}/target/${SERVICE}-*.jar /workspace/app.jar

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app
ENV PORT=8080
# Gateway has no /api context; other services do.
ENV HEALTH_PATH=/api/actuator/health
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=12 \
    CMD wget -q -O /dev/null "http://127.0.0.1:${PORT}${HEALTH_PATH}" || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
