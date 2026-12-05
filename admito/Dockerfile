# ---- build ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY backend/pom.xml backend/pom.xml
RUN mvn -q -B -f backend/pom.xml dependency:go-offline || true
COPY backend backend
RUN mvn -q -B -f backend/pom.xml -DskipTests package

# ---- run ----
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/backend/target/classes ./classes
COPY --from=build /app/backend/target/lib ./lib
ENV ADMITO_HEADLESS=true
EXPOSE 7070
# Hosts such as Render/Railway set PORT; the app reads it (default 7070).
CMD ["java", "-Djava.awt.headless=true", "-Xmx300m", "-cp", "classes:lib/*", "admito.Main"]
