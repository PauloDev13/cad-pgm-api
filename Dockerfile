# Estágio 1: Build
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app
COPY .mvn/ .mvn
COPY mvnw pom.xml ./
RUN ./mvnw dependency:go-offline
COPY src ./src
RUN ./mvnw clean package -DskipTests

# Estágio 2: Run
FROM eclipse-temurin:21-jre-alpine
# Criação de usuário não-root, permissões mínimas, HEALTHCHECK e exec com MaxRAMPercentage
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app
COPY --from=builder --chown=appuser:appgroup /app/target/*.jar /app/app.jar
USER appuser
ENV JAVA_OPTS=""
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=75.0 $JAVA_OPTS -jar /app/app.jar"]

# Estágio 1: Build
#FROM eclipse-temurin:21-jdk-alpine AS builder
#WORKDIR /app
# Copia o wrapper e o pom.xml (ajuste para Gradle se necessário)
#COPY .mvn/ .mvn
#COPY mvnw pom.xml ./
#RUN ./mvnw dependency:go-offline
#COPY src ./src
#RUN ./mvnw clean package -DskipTests

# Estágio 2: Run
#FROM eclipse-temurin:21-jre-alpine
#WORKDIR /app
#COPY --from=builder /app/target/*.jar app.jar
# O Spring Boot expõe a porta 8080 por padrão
#EXPOSE 8080
#ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]