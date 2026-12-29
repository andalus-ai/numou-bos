# BOSS PostgreSQL Persistence

This is the initial storage contract for BOSS-owned suite instances, immutable
selection snapshots, opaque Core installation references, activation operation
snapshots, and secret-free lifecycle audit records.

## Ownership

BOSS persists suite composition and orchestration records only. Numou Core
remains authoritative for package resolution, application installation
aggregates, provisioning, enablement, workers, and outbox. No Core installation
status is copied into BOSS.

## Transaction and isolation requirements

Each JDBC transaction must set the trusted tenant using
`select set_config('numou.tenant_id', ?, true)`, include tenant ID in all
predicates, and atomically commit aggregate/child/audit changes. Roll back on
failure. The schema forces row-level security and uses composite tenant-scoped
foreign keys. Application roles must not have `BYPASSRLS`.

## Creation, concurrency and replay

- Initial suite creation inserts the suite aggregate and its selected-application snapshot in one tenant-scoped transaction. The insert is create-only: an existing `(tenant_id, id)` is a conflict, never an implicit upsert. An empty initial Core installation-reference set is valid; Core references are recorded only after Core accepts installation requests.
- Selection snapshots persist an explicit position so the immutable domain list round-trips without reordering.

- Suite writes compare-and-set `(tenant_id, id, revision)`.
- Activation idempotency is unique on `(tenant_id, idempotency_key_sha256)`.
- Activation operation lookup uses `(tenant_id, id)` inside the tenant transaction runner; a cross-tenant UUID is indistinguishable from a missing operation.
- Recovery discovery filters only `REQUESTED`, `INSTALLING` and `WAITING_FOR_ENABLEMENT`, uses an exclusive `updated_at` cutoff, requires a page size from 1 through 200, and orders by `updated_at`, `created_at` and `id` for stable bounded pages. A partial index excludes terminal operations.
- Activation creation inserts the operation and its resolved-package snapshot
  in one transaction. Reusing an activation idempotency key is accepted only
  when suite instance, host profile, and the complete resolved package
  snapshot match.
- Resolved package snapshots and operation identity are immutable after
  creation. Operation updates compare-and-set the revision and atomically
  replace only opaque Core installation-reference children.
- Lifecycle command IDs are unique per tenant. Replay is accepted only when
  the persisted command fingerprint matches.
- A lifecycle transition updates the suite aggregate, its child references,
  and an audit record in one transaction. An audit conflict rolls back the
  aggregate update.
- The audit row stores the exact resulting suite revision, lifecycle status,
  update timestamp and configuration metadata. Replay reconstructs that
  historical result rather than returning a later state of the suite.
- Audit metadata is secret-free and records actor, correlation, action,
  fingerprint, revision/status transition and configuration revision.

## Scope

Migration `V1__bos_suite_persistence.sql` does not mutate or cascade-delete
Core installation records. `BosPostgresMigrationRunner` applies versioned
classpath migrations through Flyway when explicitly invoked; it is not called
implicitly at application startup. Run it with a deployment/migration role
that has DDL privileges, separately from the restricted tenant-scoped runtime
role. PostgreSQL Testcontainers coverage currently exercises suite aggregate
creation/read, duplicate-create conflict, tenant isolation, migration
repeatability, optimistic revision conflicts, aggregate/child rollback after
an injected child-write failure, lifecycle audit atomicity, and historical
lifecycle command replay. Activation-operation tests additionally exercise concurrent same-key creation, immutable package-snapshot conflict detection, rollback of partial operation/package creation, atomic installation-reference/revision updates, stale writers, and tenant-scoped idempotency. Operation lookup and bounded recovery discovery also verify tenant isolation against PostgreSQL RLS. Least-privilege deployment-role/RLS integration remains to be tested.
These JDBC adapters are not yet a production-readiness claim.
