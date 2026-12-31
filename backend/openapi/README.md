# OpenAPI contract

The versioned contract is generated from actual Spring MVC controllers and response DTOs
in a test-only Spring context. The OpenAPI generation library is not included in the
runtime application. No Swagger UI or public API documentation route is enabled.

From `backend/`:

```sh
./gradlew :api:test --tests '*OpenApiContractTest' -PwriteOpenApi
```

From `frontend/shared/`:

```sh
npm ci --ignore-scripts
npm run generate
```

Commit the generated OpenAPI JSON and TypeScript types alongside any API contract change.
Normal Backend CI regenerates the document in memory and verifies exact equality;
API Contract CI validates the document, checks generated TypeScript files for drift,
and checks backward compatibility with the PR base contract (initial baseline excluded).
The first baseline contains AP0003 only.

The generation context discovers REST controllers. When adding a controller, provide
its isolated service stub in the generation test context. Add operation IDs, parameters, response schemas and error responses
as defined in the API design. The contract test does not execute business logic,
connect to infrastructure, or replace API behavior tests.
