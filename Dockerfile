FROM eclipse-temurin:17-jdk-alpine
WORKDIR /app
COPY TodoApp.jar app.jar
CMD ["java", "-Dfile.encoding=UTF-8", "-jar", "app.jar"]
