# WSFrontend Module — OpenL Rule Services

Exposes compiled OpenL rules as REST web services. Stateless and horizontally scalable.

## Submodules

**Core**:
- **org.openl.rules.ruleservice** — Core service logic: `core/` (compilation, execution), `loader/` (rule loading), `management/` (lifecycle), `publish/` (service publishing), `conf/` (configuration)
- **org.openl.rules.ruleservice.ws** — Web service layer: REST (`jaxrs/`), Kafka (`kafka/`), admin API (`admin/`), store log data (`storelogdata/`), servlets, Spring config.
  Maven Central gets its jar, the library other projects use; its war is a GitHub release asset
- **org.openl.rules.ruleservice.ws.all** — Aggregate packaging module. Its war is a GitHub release asset: the module
  is installed into the local repository but never deployed
- **org.openl.rules.ruleservice.deployer** — Hot-deploy rule artifacts

**Annotations & common**:
- **org.openl.rules.ruleservice.annotation** — Service annotations
- **org.openl.rules.ruleservice.common** — Shared types
- **org.openl.rules.ruleservice.ws.annotation** — WS-specific annotations
- **org.openl.rules.ruleservice.ws.common** — WS shared utilities

**Data logging**:
- **org.openl.rules.ruleservice.ws.storelogdata** — Audit logging abstraction
- **org.openl.rules.ruleservice.ws.storelogdata.db** — DB-backed log storage
- **org.openl.rules.ruleservice.ws.storelogdata.db.annotation** — Annotations for DB logging

**Integration**:
- **org.openl.rules.ruleservice.kafka** — Kafka event publishing

## Request Flow

```
HTTP Request → REST Endpoint (JAX-RS via CXF)
  → Service Method Binding → Compiled Rule Execution (DEV engine)
  → Optional: Kafka publish, audit logging → Response (JSON/XML)
```

## Key Concerns

- **Performance**: Rule execution is the hot path. No synchronization hotspots, minimal overhead per invocation.
- **Thread safety**: Rule execution must be thread-safe.
- **Hot deployment**: Rules deploy atomically with zero downtime. Old versions cleaned up.
- **Data logging**: Asynchronous. Never log PII. Configurable retention.
- **OpenAPI file of a project**: Never give the swagger parser a file with plain `ParseOptions`. Take the options
  from `OpenApiReferenceGuard.parseOptions(location, projectFolder)` (`ws.common`, used by OpenL Studio and the
  OpenAPI parser of `Util/` too): it refuses a `$ref` to a remote host outside `openapi.ref.allowed.hosts` and to a
  local file outside the project with a `RefusedReferenceException` before the parser reads anything. It reads a
  path the way the parser does: OpenAPI 3.0 as it is written, up to the first `#/`, and the file must exist;
  OpenAPI 3.1 as an address, with no percent-encoded character. A file in an archive refers to no other file, and an
  archive at a remote address is never read. Every `$ref` key is checked, inside an example too, and `mapping` only
  under `discriminator`.
