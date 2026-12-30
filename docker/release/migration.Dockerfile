ARG JAVA_RUNTIME_IMAGE
FROM ${JAVA_RUNTIME_IMAGE}
WORKDIR /opt/nexaluvia
COPY classes/ classes/
COPY lib/ lib/
COPY --chmod=0444 global-bundle.pem /opt/certs/global-bundle.pem
USER 1000:1000
ENTRYPOINT ["java", "-Djava.io.tmpdir=/tmp", "-cp", "/opt/nexaluvia/classes:/opt/nexaluvia/lib/*", "com.nexaluvia.core.migration.MigrationMain"]
