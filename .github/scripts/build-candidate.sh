#!/usr/bin/env bash
set -euo pipefail
umask 077

: "${JAVA_RUNTIME_IMAGE:?}" "${NODE_RUNTIME_IMAGE:?}" "${TRIVY_IMAGE:?}" "${RDS_CA_SHA256:?}"
for image in "$JAVA_RUNTIME_IMAGE" "$NODE_RUNTIME_IMAGE" "$TRIVY_IMAGE"; do
  if [[ ! "$image" =~ ^[a-zA-Z0-9./:_-]+@sha256:[a-f0-9]{64}$ ]]; then
    echo "::error::Runtime and scanner images must be pinned by digest."
    exit 1
  fi
done
[[ "$RDS_CA_SHA256" =~ ^[a-f0-9]{64}$ ]] || exit 1
[[ "$(uname -m)" == aarch64 ]] || { echo "::error::Native ARM64 runner required."; exit 1; }

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
curl --fail --silent --show-error --proto '=https' --max-time 60 \
  https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem -o "$work/global-bundle.pem"
printf '%s  %s\n' "$RDS_CA_SHA256" "$work/global-bundle.pem" | sha256sum -c -
(
  cd backend
  echo '497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7  gradle/wrapper/gradle-wrapper.jar' | sha256sum -c -
  ./gradlew --no-daemon :api:bootJar :batch:bootJar :core:migrationDistribution
)
for service in api batch; do
  mkdir "$work/$service"
  # Exclude the plain jar and require exactly one executable artifact.
  mapfile -t jars < <(find "backend/$service/build/libs" -maxdepth 1 -name '*.jar' ! -name '*-plain.jar')
  [[ "${#jars[@]}" == 1 ]] || { echo "::error::Expected one boot jar for $service"; exit 1; }
  cp "${jars[0]}" "$work/$service/application.jar"
  cp "$work/global-bundle.pem" "$work/$service/"
  docker build --platform linux/arm64 -f docker/release/java.Dockerfile \
    --build-arg "JAVA_RUNTIME_IMAGE=$JAVA_RUNTIME_IMAGE" -t "ec-$service:candidate" "$work/$service"
done
mkdir "$work/migration"
cp -R backend/core/build/migration-distribution/. "$work/migration/"
cp "$work/global-bundle.pem" "$work/migration/"
docker build --platform linux/arm64 -f docker/release/migration.Dockerfile \
  --build-arg "JAVA_RUNTIME_IMAGE=$JAVA_RUNTIME_IMAGE" -t ec-migration:candidate "$work/migration"

services=(api batch migration www)
for service in www admin; do
  source_dir=frontend/shop
  if [[ "$service" == admin ]]; then
    source_dir=frontend/admin
    # Do not synthesize a placeholder image. Once admin exists the same checks are mandatory.
    [[ -d "$source_dir" ]] || continue
    services+=(admin)
  fi
  (
    cd "$source_dir"
    npm ci --ignore-scripts
    npm run typecheck
    npm test
    npm run build
    npm ci --omit=dev --ignore-scripts
    npm audit --omit=dev --audit-level=high
  )
  mkdir -p "$work/$service/public"
  cp "$source_dir"/{package.json,package-lock.json} "$work/$service/"
  cp -R "$source_dir"/{node_modules,.next} "$work/$service/"
  if [[ -d "$source_dir/public" ]]; then
    cp -R "$source_dir/public/." "$work/$service/public/"
  fi
  rm -rf "$work/$service/.next/cache"
  docker build --platform linux/arm64 -f docker/release/shop.Dockerfile \
    --build-arg "NODE_RUNTIME_IMAGE=$NODE_RUNTIME_IMAGE" -t "ec-$service:candidate" "$work/$service"
done

# No Docker socket or credentials are available to the scanner.
mkdir "$work/scan"
chmod 755 "$work" "$work/scan"
for service in "${services[@]}"; do
  [[ "$(docker image inspect "ec-$service:candidate" --format '{{.Architecture}}')" == arm64 ]]
  docker save "ec-$service:candidate" -o "$work/scan/image.tar"
  chmod 644 "$work/scan/image.tar"
  docker run --rm --mount "type=bind,src=$work/scan,dst=/scan,readonly" \
    "$TRIVY_IMAGE" image --input /scan/image.tar --scanners vuln \
    --severity HIGH,CRITICAL --exit-code 1 --no-progress
  rm "$work/scan/image.tar"
done
