# syntax=docker/dockerfile:1
# Backend (porta 8080). Contexto de build = raiz do repositório (o reator Maven precisa do pom agregador e dos
# dois módulos):  docker build -f backend/Dockerfile .
# Os testes rodam no CI (exigem Docker para o Testcontainers); a imagem só empacota.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY backend/pom.xml backend/pom.xml
COPY central-mock/pom.xml central-mock/pom.xml
# Dependências numa camada própria: mudar o código não baixa tudo de novo.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q -pl backend dependency:go-offline
COPY backend/src backend/src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q -pl backend package -DskipTests \
    && cp backend/target/backend-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY --from=build --chown=app:app /app.jar app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=10 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
