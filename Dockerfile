# Estágio de build (multi-arquitetura: funciona em ARM Ampere e AMD64 na Oracle Cloud)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B clean package -DskipTests \
    && cp "$(ls target/*.jar | grep -v -- '-plain.jar' | head -n 1)" /build/app.jar

# Estágio final (leve, sem root e no fuso de Brasília)
FROM eclipse-temurin:21-jre
ENV TZ=America/Sao_Paulo
WORKDIR /app
RUN addgroup --system appgroup && adduser --system --ingroup appgroup appuser
COPY --from=build --chown=appuser:appgroup /build/app.jar app.jar
USER appuser
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:--XX:MaxRAMPercentage=75.0} -Duser.timezone=America/Sao_Paulo -Dserver.port=${PORT:-8080} -jar app.jar"]
