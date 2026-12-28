# Numou BOSS Contributor and Agent Guidelines

These rules apply to all contributors and AI agents working in this repository.

## Before changing code

1. Read [BOSS Architecture Foundation](docs/architecture/BOS-FOUNDATION.md) and [Capability Composition Contract](docs/architecture/BOS-CAPABILITY-COMPOSITION.md).
2. Inspect the current Numou Core Application Platform contracts and the owning business capability contracts before adding dependencies or APIs.
3. Confirm whether a requested invariant belongs to BOSS, Numou Core, Tenancy, Identity, Security, Finance, or another business capability.
4. Inspect actual Maven reactor roots, tests, migrations, CI and consumers. Do not assume a repository-root Maven build exists.
5. Prefer a small, verifiable milestone over speculative scaffolding.

## Ownership and boundaries

- BOSS owns business-application composition and product-level suite lifecycle, not the domain invariants of the capabilities it composes.
- Do not recreate application manifests, capability resolution, tenant installation persistence, generic provisioning outbox/worker, or operator redrive if those remain owned by Numou Core Application Platform.
- Do not create a second tenant, person, organization, principal, authentication, authorization, subscription, billing, accounting, workflow or document model.
- Do not reach into another capability's persistence model, database tables, private classes or internal APIs.
- Use public domain/application contracts in-process and versioned contracts across process boundaries.
- A suite manifest requests capabilities and permissions; it cannot grant permissions or bypass entitlement, authorization, compatibility or policy checks.
- Application activation, subscription entitlement, actor authorization and resource authorization are separate decisions.
- Sharia is an optional domain/policy composition, not a global assumption in BOSS or Numou Core.
- Do not execute arbitrary code from a suite descriptor or package.

## Reliability and security

- Carry trusted tenant and actor context from the host; never accept caller-selected tenant identity as authority.
- Use idempotency for commands that provision or mutate external resources.
- Use durable outbox/inbox patterns where cross-capability side effects require reliable delivery.
- Model retries, terminal failures, compensation and operator recovery explicitly.
- Preserve immutable audit/history for suite changes and installation operations.
- Keep secrets in the authoritative secret-management capability; store references, not plaintext.
- Fail closed for unresolved required capabilities, permissions, policy and incompatible versions.

## Documentation and verification

- Update architecture documents when ownership, public contracts, lifecycle or compatibility changes.
- Add ADRs for durable cross-capability decisions.
- Test domain invariants without infrastructure; test adapters against their actual persistence/transport boundaries.
- Report exact commands and results. Never claim a build, test, deployment or migration passed without evidence.
- Do not delete or migrate source from another repository without source/test parity, independent build, CI, publication and consumer migration evidence.
- Do not merge pull requests or make destructive changes without explicit user authorization.

## Scope discipline

A capability is a business boundary, not automatically a microservice, Maven artifact, database, team or deployment unit. Keep BOSS independently composable and avoid splitting modules solely to increase repository count.
