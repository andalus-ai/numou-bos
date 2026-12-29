# B3 — Suite Activation Orchestration

## Scope

B3 introduces the BOSS application-level activation coordinator and durable workflow contract. It is an orchestration layer only: Core remains the authority for package resolution, application installation, provisioning, installation status and enablement.

## Activation sequence

1. Resolve the verified actor and tenant from the host security context; tenant identity is never accepted from the activation command.
2. Load the suite instance using both tenant ID and suite instance ID.
3. Evaluate actor authorization, subscription entitlement and configuration-schema validation as separate gates.
4. Ask the trusted Core integration adapter to resolve each selected application reference to one concrete package version and verify compatibility with the host profile.
5. Atomically create or replay a durable activation operation, uniquely keyed by tenant and a SHA-256 hash of the caller idempotency key.
6. Move a READY suite instance to ACTIVATING using optimistic revision persistence.
7. Request each missing Core installation with a deterministic idempotency key derived from the durable operation ID and application ID.
8. Persist opaque Core installation references in BOSS; Core owns all installation states and workers.
9. Query Core for enablement. If any selected application is not ENABLED, keep the suite pending and allow reconciliation/retry.
10. Mark the BOSS suite ACTIVE only after Core confirms every referenced installation is enabled.

## Ownership and consistency

- `SuiteActivationOperation` stores the BOSS workflow identity, concrete package selection, progress, failure code and opaque installation references.
- It does not copy Core installation status, package digest, worker lease, transition history or provisioning state.
- `SuiteActivationOperationRepository.createIfAbsent` must enforce uniqueness on (tenant, idempotency-key hash) atomically.
- Both operation and suite instance saves use optimistic revision checks.
- The Core adapter must use Core's `RequestApplicationInstallationHandler`, which already enforces its own verified actor context, package catalog validation, compatibility check, idempotency and outbox-backed request persistence.
- A crash after Core accepts a request but before BOSS records the reference is recoverable: retry uses the same Core idempotency key and Core returns the original installation.
- A crash after BOSS records the suite as ACTIVE but before the operation is marked ACTIVE is reconciled by checking Core's authoritative enabled state and completing the operation.
- There is no assumed distributed transaction across BOSS and Core.

## Required adapters

The application module defines ports for:
- verified actor context;
- suite-instance persistence;
- suite activation authorization;
- subscription entitlement;
- configuration-schema validation;
- concrete package resolution/compatibility via Core;
- Core installation request and enabled-state inspection;
- durable activation-operation persistence.

These ports intentionally have no infrastructure implementation in B3. The Core package resolver adapter must compose Core's trusted package catalog and capability compatibility resolver; it must not parse package manifests or implement SemVer/capability resolution itself. The Core installation adapter must delegate to Core's request handler and tenant-scoped installation query port.

## Failure and recovery

A partially completed operation retains its resolved package snapshot and already accepted Core installation references. Retries must use that immutable snapshot and the same operation-derived Core idempotency keys. An operation may be marked failed with a stable code and retried without discarding progress. Pending enablement is not a failure; it remains reconcilable.

## Independent security gates

- Actor authorization is not subscription entitlement.
- Entitlement is not resource authorization.
- Tenant scope comes from verified context and is applied to every BOSS repository/Core query.
- Configuration validity is not Sharia approval.
- Sharia policy applicability and approval remain owned by the relevant governance/Sharia capabilities.

## Deferred

B3 does not add HTTP endpoints, database adapters, background polling scheduler, compensation/uninstall behavior, suite upgrade workflow or UI. These follow after adapter contracts and Core focused CI/adapter readiness are verified.
