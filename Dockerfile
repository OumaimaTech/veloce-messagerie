FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY . .
RUN mvn -B -ntp -pl serveur -am package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/serveur/target/serveur.jar app.jar
RUN useradd -m appuser && mkdir /data && chown appuser /data
USER appuser
ENV MESSAGERIE_BDD=/data/messagerie.db
EXPOSE 5910 5911 5912
ENTRYPOINT ["java", "-Dveloce.ecoute=0.0.0.0", "-Dveloce.portVideo=5912", "-jar", "app.jar", "5910"]
