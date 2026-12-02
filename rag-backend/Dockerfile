# Spring Boot backend: build with Maven, run on a JRE
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
# cache ของ Maven (~/.m2) เก็บไว้ข้าม build ไม่ต้องโหลด dependency ใหม่ทุกครั้ง (test รันใน IntelliJ แทน)
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package && cp target/rag-backend-*.jar app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --create-home --uid 10001 app
COPY --from=build /build/app.jar app.jar
USER app
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
