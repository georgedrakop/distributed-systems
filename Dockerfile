# syntax=docker/dockerfile:1
#
# Ένα Dockerfile για όλο το MyCityGov. Το compose.yaml διαλέγει τι χτίζεται:
#   target: govapp                          -> η εφαρμογή του δήμου (govapp/)
#   target: module, args: MODULE=<φάκελος>  -> μία εφαρμογή του analytics-kafka_app/
#                                              (registry, gateway, analytics-api, analytics-worker,
#                                               analytics-admin, stats-worker)
# Τα στάδια build τρέχουν μία φορά και τα μοιράζονται όλες οι εικόνες. Τα tests ΔΕΝ τρέχουν εδώ:
# τρέχουν με ./mvnw test πριν από το push.
# Κανένα μυστικό δεν μπαίνει στην εικόνα: οι ρυθμίσεις έρχονται από το περιβάλλον (compose / govapp/.env).

ARG JAVA_VERSION=21

# ---------------------------------------------------------------- build: govapp (Spring Boot 4)
FROM maven:3.9-eclipse-temurin-${JAVA_VERSION} AS govapp-build
WORKDIR /build
COPY govapp/pom.xml ./pom.xml
COPY govapp/src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests package \
 && cp target/govapp-*.jar /app.jar

# ---------------------------------------------------------------- build: analytics-kafka_app (όλα τα modules)
FROM maven:3.9-eclipse-temurin-${JAVA_VERSION} AS analytics-build
WORKDIR /build
COPY analytics-kafka_app/ ./
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests package

# ---------------------------------------------------------------- κοινή βάση εκτέλεσης
FROM eclipse-temurin:${JAVA_VERSION}-jre AS runtime
WORKDIR /app
# Χωρίς root: ένας χρήστης μόνο για την εφαρμογή
RUN useradd --system --uid 10001 --home-dir /app app \
 && mkdir -p /app/uploads /app/logs \
 && chown -R app /app
# Η μνήμη ορίζεται ανά υπηρεσία στο compose (JAVA_OPTS)
ENV JAVA_OPTS=""
USER app
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

# ---------------------------------------------------------------- εικόνα: govapp
FROM runtime AS govapp
COPY --from=govapp-build --chown=app /app.jar /app/app.jar
EXPOSE 8090

# ---------------------------------------------------------------- εικόνα: ένα module του analytics-kafka_app
FROM runtime AS module
ARG MODULE
COPY --from=analytics-build --chown=app /build/${MODULE}/target/${MODULE}-*.jar /app/app.jar
