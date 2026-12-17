# Image de l'application. Contexte de construction : racine du dépôt
# (voir deploy/docker-compose.yml : context ..).
FROM eclipse-temurin:21-jdk AS construction
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY sentinelle-semantique/pom.xml sentinelle-semantique/
COPY sentinelle-ingestion/pom.xml sentinelle-ingestion/
COPY sentinelle-application/pom.xml sentinelle-application/
COPY api/ api/
COPY ontology/ ontology/
COPY sentinelle-semantique/src/ sentinelle-semantique/src/
COPY sentinelle-ingestion/src/ sentinelle-ingestion/src/
COPY sentinelle-application/src/ sentinelle-application/src/
# Les tests tournent en CI (Testcontainers) ; l'image se contente d'empaqueter.
RUN ./mvnw -B -q package -DskipTests -Dspotless.check.skip=true -Djacoco.skip=true

FROM eclipse-temurin:21-jre
# Images versionnées (L8.1) : étiquette = version publiée (.github/workflows/publication.yml).
ARG VERSION=dev
ARG REVISION=inconnue
LABEL org.opencontainers.image.title="Sentinelle — application" \
      org.opencontainers.image.version="$VERSION" \
      org.opencontainers.image.revision="$REVISION" \
      org.opencontainers.image.source="https://github.com/hamadou99/add_sys_secure" \
      org.opencontainers.image.licenses="LicenseRef-Proprietaire"
RUN groupadd --system sentinelle && useradd --system --gid sentinelle --home-dir /var/lib/sentinelle sentinelle \
    && mkdir -p /var/lib/sentinelle/tdb2 /var/lib/sentinelle/lots /var/lib/sentinelle/sauvegardes \
    && chown -R sentinelle:sentinelle /var/lib/sentinelle
WORKDIR /opt/sentinelle
COPY --from=construction /src/sentinelle-application/target/sentinelle-application.jar app.jar
USER sentinelle
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
  CMD curl -fsS http://localhost:8080/actuator/health/liveness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/opt/sentinelle/app.jar"]
