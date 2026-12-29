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

See [BOSS Architecture Foundation](docs/architecture/BOS-FOUNDATION.md), [Capability Composition Contract](docs/architecture/BOS-CAPABILITY-COMPOSITION.md), [Core Application Platform Integration Audit](docs/architecture/CORE-APPLICATION-PLATFORM-INTEGRATION-AUDIT.md), and [Suite Domain Model](docs/architecture/BOS-SUITE-DOMAIN-MODEL.md), and [Suite Catalog and Validation](docs/architecture/BOS-SUITE-CATALOG-VALIDATION.md).

## Start here

1. [Contributor and agent guidelines](AGENTS.md)
2. [Architecture foundation and ownership](docs/architecture/BOS-FOUNDATION.md)
3. [Capability composition contract](docs/architecture/BOS-CAPABILITY-COMPOSITION.md)
4. [Core Application Platform integration audit](docs/architecture/CORE-APPLICATION-PLATFORM-INTEGRATION-AUDIT.md)
5. [Suite domain model](docs/architecture/BOS-SUITE-DOMAIN-MODEL.md)

## Implementation status

The B0 source/contract audit is recorded. B1 introduces the framework-neutral suite domain model; B2 adds a read-only suite catalog port and a suite composition validation application service with deterministic reports and Core compatibility delegation. The Core Application Platform PostgreSQL adapter compile blocker and incomplete CI evidence remain upstream integration gates. BOSS has no catalog persistence adapter or runtime/Core installation adapter yet; do not implement a second installation engine or capability resolver.

## Architecture principles

- Neutral by default; Sharia-specific behavior is composed from dedicated capabilities.
- Product composition, not duplicated business logic.
- Explicit capability contracts and dependency constraints.
- Tenant isolation and authorization enforced by authoritative platform/security boundaries.
- Declarative, versioned suite definitions; no arbitrary package code execution.
- Idempotent provisioning and recoverable lifecycle operations.
- Support SaaS first without making the domain SaaS-only; retain standalone, modular-monolith, distributed and on-premise composition options.
