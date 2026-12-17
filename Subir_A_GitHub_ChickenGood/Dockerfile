# Etapa 1: Compilación con Maven + JDK 17
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

# Etapa 2: Imagen ligera lista para despliegue web 24/7 (Render, Railway, Fly.io, Docker)
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app/target/classes ./classes
COPY --from=build /app/target/lib ./lib
COPY web ./web

ENV DB_MODE=h2
ENV PORT=8080
EXPOSE 8080

CMD ["sh", "-c", "java -cp classes:lib/* ServidorWeb"]
