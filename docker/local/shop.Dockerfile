FROM node:24-bookworm-slim AS build
WORKDIR /app
COPY frontend/shop/package.json frontend/shop/package-lock.json ./
RUN npm ci --ignore-scripts
COPY frontend/shop/app app
COPY frontend/shop/src src
COPY frontend/shop/proxy.ts frontend/shop/tsconfig.json ./
ENV NEXT_TELEMETRY_DISABLED=1
RUN npm run build

FROM node:24-bookworm-slim
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1
COPY --from=build --chown=node:node /app /app
USER node
CMD ["npm", "start", "--", "--hostname", "0.0.0.0"]
