FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN chmod +x mvnw && ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 clearsight \
    && useradd --system --uid 10001 --gid clearsight --home-dir /app --create-home --shell /usr/sbin/nologin clearsight
WORKDIR /app
COPY --from=build --chown=clearsight:clearsight /src/target/clearsight.jar /app/clearsight.jar
COPY --chown=clearsight:clearsight docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chmod 755 /app/docker-entrypoint.sh
USER clearsight
EXPOSE 8080
ENV PORT=8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=12 \
    CMD sh -c 'curl -fsS "http://127.0.0.1:${PORT:-8080}/actuator/health" || exit 1'
ENTRYPOINT ["/app/docker-entrypoint.sh"]
