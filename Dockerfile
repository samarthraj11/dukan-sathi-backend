# Builds the backend and runs it. Used by Render, Cloud Run and similar hosts.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
# Fetch dependencies first, so a code change does not download them again.
RUN ./gradlew --no-daemon -q dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon -q bootJar -x test

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
# The host sets PORT; the app reads it. Keep the heap small for 512 MB machines.
ENV JAVA_TOOL_OPTIONS="-Xmx300m"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
