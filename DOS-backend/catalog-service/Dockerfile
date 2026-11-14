
FROM eclipse-temurin:24-jre

WORKDIR /app

COPY target/catalog-service-1.0-SNAPSHOT.jar app.jar

EXPOSE 8091

CMD ["java", "-jar", "app.jar"]
