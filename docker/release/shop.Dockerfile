ARG NODE_RUNTIME_IMAGE
FROM ${NODE_RUNTIME_IMAGE}
WORKDIR /opt/nexaluvia
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3000 HOSTNAME=0.0.0.0
COPY --chown=1000:1000 package.json package-lock.json ./
COPY --chown=1000:1000 node_modules/ node_modules/
COPY --chown=1000:1000 .next/ .next/
COPY --chown=1000:1000 public/ public/
USER 1000:1000
EXPOSE 3000
CMD ["node", "node_modules/next/dist/bin/next", "start", "--hostname", "0.0.0.0"]
