# Use a reviewed AWS for Fluent Bit ARM64 image by digest (no mutable default).
ARG FLUENT_BIT_IMAGE
FROM ${FLUENT_BIT_IMAGE}
COPY --chmod=0444 nexaluvia.conf /fluent-bit/etc/nexaluvia.conf
USER 1001
