FROM eclipse-temurin:17-jdk-alpine

WORKDIR /app

COPY *.java ./

RUN javac -encoding UTF-8 -d . *.java

EXPOSE 8080
CMD ["java", "-Dfile.encoding=UTF-8", "sanpham.TodoWebApp"]
