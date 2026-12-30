FROM opensearchproject/opensearch:3.0.0

USER 1000

RUN if ! bin/opensearch-plugin list | grep -qx analysis-kuromoji; then \
        bin/opensearch-plugin install --batch analysis-kuromoji; \
    fi
