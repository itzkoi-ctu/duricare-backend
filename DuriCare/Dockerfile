FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
RUN groupadd --system duricare && useradd --system --gid duricare duricare
COPY --chown=duricare:duricare target/DuriCare-0.0.1-SNAPSHOT.jar /app/app.jar
USER duricare
EXPOSE 8080
ENTRYPOINT ["java", "-Xms256m", "-Xmx768m", "-jar", "/app/app.jar"]
