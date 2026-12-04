# syntax=docker/dockerfile:1
# Central de Convênios simulada (porta 8081). Contexto de build = raiz do repositório (o reator Maven precisa do pom
# agregador e dos dois módulos):  docker build -f central-mock/Dockerfile .
# Os testes rodam no CI; a imagem só empacota.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY backend/pom.xml backend/pom.xml
COPY central-mock/pom.xml central-mock/pom.xml
# Dependências numa camada própria: mudar o código não baixa tudo de novo.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q -pl central-mock dependency:go-offline
COPY central-mock/src central-mock/src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q -pl central-mock package -DskipTests \
    && cp central-mock/target/central-mock-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY --from=build --chown=app:app /app.jar app.jar
USER app
EXPOSE 8081
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=10 \
    CMD curl -fsS http://localhost:8081/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
