# 1) UI: Vite writes into backend/src/main/resources/static
FROM node:22-alpine AS ui
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# 2) Backend jar, with the built UI inside
FROM maven:3.9-eclipse-temurin-21 AS jar
WORKDIR /src/backend
COPY backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=ui /src/backend/src/main/resources/static ./src/main/resources/static
RUN mvn -q -B package -DskipTests

# 3) Runtime
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 app && mkdir /data && chown app /data
WORKDIR /app
COPY --from=jar /src/backend/target/qa-dashboard.jar app.jar
USER app
ENV DB_URL=jdbc:h2:file:/data/qa-dashboard
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
