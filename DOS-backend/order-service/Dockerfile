
FROM eclipse-temurin:24-jre

WORKDIR /app

COPY target/order-service-1.0-SNAPSHOT.jar app.jar

EXPOSE 8092

CMD ["java", "-jar", "app.jar"]
