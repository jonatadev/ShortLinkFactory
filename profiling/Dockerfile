# syntax=docker/dockerfile:1
# Imagem de profiling: mesmo build do Dockerfile da raiz, mas com o JDK completo no runtime
# (jcmd, jfr, jstack) em vez do JRE. Usada só por docker-compose.profiling.yml.
#
# Base Ubuntu, não Alpine: no eclipse-temurin:21-jdk-alpine o "jcmd JFR.dump" falha sempre
# ("Could not copy recording data. Unexpected error during I/O operation").

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jdk
WORKDIR /app

RUN groupadd --system app && useradd --system --gid app app \
    && mkdir /profiling-saida && chown app:app /profiling-saida
COPY --from=build /build/target/shortlinkfactory-*.jar app.jar
USER app

EXPOSE 8080 9010
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=5 \
  CMD wget -qO- http://localhost:8080/actuator/health | grep -q '"status":"UP"' || exit 1

# OPCOES_JVM_PROFILING vem do docker-compose.profiling.yml (JFR, JMX, heap dump em OOM).
ENTRYPOINT ["sh", "-c", "exec java $OPCOES_JVM_PROFILING -XX:MaxRAMPercentage=75 -jar /app/app.jar"]
