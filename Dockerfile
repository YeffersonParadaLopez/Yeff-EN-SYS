FROM node:24-bookworm-slim AS web
WORKDIR /build/frontend
COPY frontend/package*.json ./
RUN npm ci --no-fund --no-audit
COPY frontend/ ./
RUN npm test && npm run build

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build/backend
COPY backend/ ./
COPY --from=web /build/frontend/dist /build/frontend/dist
RUN mvn -B -ntp clean package

FROM eclipse-temurin:21-jre
RUN mkdir -p /app/data && chown -R 10001:10001 /app
WORKDIR /app
COPY --from=build /build/backend/target/yeff.jar /app/yeff.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/yeff.jar"]
