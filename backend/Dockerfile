FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jdk-jammy
RUN apt-get update && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --create-home warehouse
WORKDIR /app
COPY --from=build /build/target/warehouse-0.0.1-SNAPSHOT.jar app.jar
USER warehouse
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -Djava.awt.headless=true"
ENV SPRING_CONFIG_LOCATION="classpath:/application-cloud.properties"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
