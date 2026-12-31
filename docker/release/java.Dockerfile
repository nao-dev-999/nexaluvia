# Supply an approved multi-architecture image by digest; no mutable default.
ARG JAVA_RUNTIME_IMAGE
FROM ${JAVA_RUNTIME_IMAGE}
WORKDIR /opt/nexaluvia
COPY --chmod=0444 application.jar application.jar
COPY --chmod=0444 global-bundle.pem /opt/certs/global-bundle.pem
USER 1000:1000
ENTRYPOINT ["java", "-Djava.io.tmpdir=/tmp", "-jar", "/opt/nexaluvia/application.jar"]
