# Build from the repository root: docker build -f deploy/Dockerfile .
# If the registry refuses with "too many requests", build with IMAGES=mirror.gcr.io/library instead.
ARG IMAGES=docker.io/library
FROM ${IMAGES}/node:24-alpine AS web
WORKDIR /src/web
COPY web/package.json web/package-lock.json ./
RUN npm ci --ignore-scripts
COPY contract /src/contract
COPY web ./
RUN npm run build

FROM ${IMAGES}/eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY server/.mvn server/.mvn
COPY server/mvnw server/pom.xml server/
RUN cd server && ./mvnw -q -B -Dspotless.check.skip dependency:go-offline
COPY contract contract
COPY server/src server/src
RUN cd server && ./mvnw -q -B -DskipTests -Dspotless.check.skip package \
    && java -Djarmode=tools -jar target/app.jar extract --destination /out

FROM ${IMAGES}/eclipse-temurin:25-jre
RUN useradd --system --no-create-home app
WORKDIR /app
COPY --from=build /out .
# Used only where this server also serves the pages (WEB_ROOT). Elsewhere the edge has its own copy.
COPY --from=web /src/web/dist web
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+UseSerialGC"
# Training run for the ahead-of-time cache. It starts the application without a database.
RUN SPRING_PROFILES_ACTIVE=train java -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh -jar app.jar \
    && test -s app.aot
USER app
EXPOSE 8080 8081
CMD ["java", "-XX:AOTCache=app.aot", "-jar", "app.jar"]
