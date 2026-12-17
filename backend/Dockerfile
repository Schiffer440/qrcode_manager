# ---- Build ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Dépendances d'abord : ce calque reste en cache tant que pom.xml ne change pas.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline

COPY src/ src/
# Les tests tournent en CI (ils ont besoin d'une base), pas pendant le build de l'image.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests \
 && cp target/*.jar app.jar

# ---- Exécution ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 spring
USER spring
COPY --from=build /app/app.jar app.jar
EXPOSE 8080
# Le tas de la JVM est réglé sur la mémoire du conteneur (75 %), pas sur celle de la machine hôte :
# l'offre gratuite de Render n'a que 512 Mo, et un dépassement fait tuer le conteneur (ADR 0015).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
