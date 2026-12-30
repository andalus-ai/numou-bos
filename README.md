# Numou BOSS

**Numou BOSS** is the product-composition capability for building and operating modular business applications from reusable Numou capabilities.

It is the backend foundation intended to power **Syirkah.com / Syirkah BOSS**, while remaining neutral enough to support other business products, industries, SaaS offerings and deployment profiles.

## Position in the Numou ecosystem

Numou BOSS is not an ERP domain, a second application platform, or a container for every business capability.

- **Numou Core / Application Platform** owns generic application package descriptors, capability compatibility resolution, tenant application installation lifecycle, durable provisioning coordination and operator operations.
- **Numou BOSS** owns BOSS-specific business application composition: business-suite definitions, customer-facing module selection, business workspace composition, suite lifecycle and the product-facing orchestration contract.
- **Business capabilities** such as Finance, Commerce, Workforce, Project, Asset, Partnership and Syirkah own their own business invariants, data and public contracts.
- **Numou Tenancy, Identity and Security** remain authoritative for tenant, identity and authorization concerns.
- **Alhambra** provides the UI/design-system implementation; BOSS does not own a parallel UI framework.

See [BOSS Architecture Foundation](docs/architecture/BOS-FOUNDATION.md), [Capability Composition Contract](docs/architecture/BOS-CAPABILITY-COMPOSITION.md), [Core Application Platform Integration Audit](docs/architecture/CORE-APPLICATION-PLATFORM-INTEGRATION-AUDIT.md), [Suite Domain Model](docs/architecture/BOS-SUITE-DOMAIN-MODEL.md), [Suite Catalog and Validation](docs/architecture/BOS-SUITE-CATALOG-VALIDATION.md), [Suite Activation](docs/architecture/BOS-SUITE-ACTIVATION.md), [Workspace Composition](docs/architecture/BOS-WORKSPACE-COMPOSITION.md), [Suite Lifecycle Operations](docs/architecture/BOS-SUITE-LIFECYCLE-OPERATIONS.md), [PostgreSQL Persistence](docs/architecture/BOS-POSTGRES-PERSISTENCE.md), and [Activation Recovery](docs/architecture/BOS-ACTIVATION-RECOVERY.md).

## Start here

1. [Contributor and agent guidelines](AGENTS.md)
2. [Architecture foundation and ownership](docs/architecture/BOS-FOUNDATION.md)
3. [Capability composition contract](docs/architecture/BOS-CAPABILITY-COMPOSITION.md)
4. [Core Application Platform integration audit](docs/architecture/CORE-APPLICATION-PLATFORM-INTEGRATION-AUDIT.md)
5. [Suite domain model](docs/architecture/BOS-SUITE-DOMAIN-MODEL.md)

## Implementation status

B0–B2 establish the architecture, suite domain, catalog and deterministic composition validation. B3 adds durable activation-operation contracts and an orchestration service that separates authorization, entitlement and configuration gates, resolves concrete packages through a Core adapter, delegates installation requests to Core, and waits for Core enablement before activating a suite. B4 adds the framework-neutral business workspace composition projection for suite-backed and focused-application workspaces. B5 adds authorized, optimistic, audited suspend/resume/archive/configuration commands with command replay contracts. B5.1 closes the activation replay crash window; B5.2 adds stable lifecycle command fingerprints. B5.3 introduces the PostgreSQL adapter module and tenant-isolated relational schema. B5.4 adds the tenant transaction runner and optimistic JdbcSuiteInstanceRepository. B5.5 adds JdbcSuiteActivationOperationRepository with atomic idempotency, resolved-package snapshots and installation-reference persistence. B5.6 adds JdbcSuiteLifecycleRepository: tenant-scoped replay lookup, command-fingerprint validation, optimistic suite revision updates, atomic lifecycle audit insertion and persisted historical result snapshots for exact replay. B5.7 adds create-only JDBC persistence for initial suite aggregates and their selection/configuration snapshots in one tenant-scoped transaction. B5.8 adds PostgreSQL Testcontainers coverage for create/read, duplicate-create conflicts and tenant isolation, and preserves declared selection order across persistence. B5.9 adds an explicit Flyway migration runner and repeatability coverage; migrations are never applied implicitly by repository construction or request startup. B5.10 adds PostgreSQL tests for optimistic revision conflicts, rollback after injected child-write and audit-write failures, and lifecycle replay returning the original transition result. B5.11 adds PostgreSQL Testcontainers coverage for activation-operation idempotency under concurrent requests, immutable resolved-package replay, atomic operation/package creation, atomic installation-reference updates, stale-writer rejection and tenant-scoped idempotency. B5.12 adds application-service recovery tests proving that replay repairs an ACTIVE suite's operation snapshot without duplicate Core requests and fails closed when Core reports a referenced installation disabled. B5.13 adds tenant-scoped lookup by activation operation ID and an explicit recovery command that rechecks authorization, entitlement and configuration, uses the immutable stored package snapshot, and reuses stable Core request idempotency. B5.14 adds tenant-scoped, bounded discovery of REQUESTED, INSTALLING and WAITING_FOR_ENABLEMENT operations with exclusive age cutoff, deterministic ordering and a partial PostgreSQL index. Discovery is read-only; FAILED operations are not silently retried. B5.15 adds durable tenant-scoped recovery claims with expiring leases, owner checks and fencing tokens, without changing activation business status or updated timestamps. B5.16 adds an authorized application lease service that derives tenant and owner from verified actor context, checks suite activation authorization, and bounds leases to 15 seconds–5 minutes. Requiring a live fencing token at the recovery execution entry point remains follow-up work. Host authorization adapters, Core adapters, scheduled reconciliation, suite upgrades, optional application changes, export and UI integrations also remain; do not implement a second installation engine or capability resolver.

## Architecture principles

- Neutral by default; Sharia-specific behavior is composed from dedicated capabilities.
- Product composition, not duplicated business logic.
- Explicit capability contracts and dependency constraints.
- Tenant isolation and authorization enforced by authoritative platform/security boundaries.
- Declarative, versioned suite definitions; no arbitrary package code execution.
- Idempotent provisioning and recoverable lifecycle operations.
- Support SaaS first without making the domain SaaS-only; retain standalone, modular-monolith, distributed and on-premise composition options.
