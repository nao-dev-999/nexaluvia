# OpenAPI contract

Maintain `openapi.yaml` manually, separately from Java, according to the API design.
Do not generate it from controllers or add OpenAPI-specific Java annotations.
No Springdoc, Swagger UI or public API documentation route is enabled.

For each API change, update the YAML, implementation and contract tests together.
From `backend/`:

```sh
./gradlew :api:test
```

MockMvc tests compare actual AP0001–AP0003 and AP0008–AP0011 response status, media type, declared headers
and JSON structure (including nullability) with the YAML. The test helper covers
the schema constructs currently used by these APIs, not every OpenAPI feature.
Add appropriate contract cases and extend the helper as new APIs are implemented.

From `frontend/shared/`:

```sh
npm ci --ignore-scripts
npm run generate
```

Commit the YAML and generated TypeScript types alongside any API contract change.
API Contract CI validates the YAML, checks generated types for drift, and blocks
backward-incompatible changes against the PR base contract (including the old JSON
baseline during migration). The current contract contains AP0001–AP0003 and AP0008–AP0011.
