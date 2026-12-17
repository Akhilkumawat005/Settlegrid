FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
COPY config ./config
COPY settlegrid-contracts/pom.xml ./settlegrid-contracts/pom.xml
COPY ledger-service/pom.xml ./ledger-service/pom.xml
COPY clearing-netting-service/pom.xml ./clearing-netting-service/pom.xml
COPY orchestrator-service/pom.xml ./orchestrator-service/pom.xml

ARG SERVICE_MODULE
COPY settlegrid-contracts/src ./settlegrid-contracts/src
COPY ${SERVICE_MODULE}/src ./${SERVICE_MODULE}/src

RUN mvn -B -pl ${SERVICE_MODULE} -am -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app

ARG SERVICE_MODULE
COPY --from=builder /build/${SERVICE_MODULE}/target/*.jar /app/app.jar

RUN chown -R appuser:appgroup /app
USER appuser

EXPOSE 8081 8082 8083
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
