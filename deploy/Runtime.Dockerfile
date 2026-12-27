# El JAR ya pasó la batería de pruebas en el flujo de GitHub.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --chmod=0444 --chown=10001:10001 yeff.jar /app/yeff.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/yeff.jar"]
