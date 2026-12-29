# B5 — Suite Lifecycle Operations

## Scope

B5 adds explicit product-level commands for suspending, resuming, archiving and updating the configuration revision of a suite instance. These operations mutate only the BOSS suite projection and its metadata. They do not disable, uninstall, delete or otherwise mutate the referenced Core application installations.

## Command contract

Every command carries a stable command UUID for retry/idempotency, the suite instance ID, expected aggregate revision, one explicit lifecycle action, and a new immutable configuration revision only for configuration updates. The tenant and actor are resolved from verified host context; caller-supplied tenant identity is never authoritative.

## Authorization and consistency

- `SuiteLifecycleAuthorizationPort` checks the specific action against the suite resource.
- Configuration changes are validated against the authoritative configuration schema before persistence.
- `SuiteLifecycleRepository.findReplay` checks command identity before loading the current aggregate, allowing a retry after a successful transition to return the original result.
- `ManageSuiteCommand.fingerprint()` computes a stable SHA-256 over the suite ID, expected revision, action and immutable configuration metadata (excluding the command UUID). The fingerprint is stored in the audit record so an adapter can reject reuse of a command UUID with a different payload, including a different configuration digest or external reference.
- Replay lookup must compare both the tenant-scoped command UUID and the fingerprint; a match returns the original result, while a mismatch fails closed.
- `saveWithAudit` must atomically compare the expected revision, persist the new suite instance and append its secret-free audit record. A database adapter must implement this as one local transaction.
- Concurrent updates fail on optimistic revision conflict; callers must reload and deliberately issue a new command.

## Lifecycle semantics

| Action | Allowed source state | Result |
|---|---|---|
| Suspend | ACTIVE | SUSPENDED |
| Resume | SUSPENDED | ACTIVE |
| Archive | DRAFT, READY, SUSPENDED, FAILED | ARCHIVED |
| Update configuration | Any state except ARCHIVING or ARCHIVED | Same lifecycle state, next configuration revision |

Archiving advances through the domain's `ARCHIVING` transition before `ARCHIVED`. The persisted revision therefore advances by two. This is a product lifecycle transition only; all Core installation references and capability-owned business records are retained.

Configuration metadata contains schema reference, content digest, external reference and revision timestamp. Configuration payloads and secrets remain in their authoritative stores.

## Deferred work

B5.2 adds a deterministic command-payload fingerprint to lifecycle commands and audit metadata. This makes replay conflict detection verifiable without persisting configuration payloads or secrets. A repository adapter must use the fingerprint as part of its command-idempotency record.

B5 does not yet implement suite package upgrades, optional application add/remove, Core installation compensation, export/retention orchestration, persistence adapters, HTTP endpoints, scheduled reconciliation or operator tooling. Those require dedicated contracts with Core and the owning capabilities; no implicit uninstall or cascade deletion is permitted.