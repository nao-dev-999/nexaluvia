FROM opensearchproject/opensearch:3.0.0
RUN if ! bin/opensearch-plugin list | grep -qx analysis-kuromoji; then bin/opensearch-plugin install --batch analysis-kuromoji; fi
