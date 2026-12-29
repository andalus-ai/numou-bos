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

## Concurrency and replay

- Suite writes compare-and-set `(tenant_id, id, revision)`.
- Activation idempotency is unique on `(tenant_id, idempotency_key_sha256)`.
- Activation creation inserts the operation and its resolved-package snapshot
  in one transaction. A uniqueness race is resolved by reading the winning
  operation under the same tenant context.
- Reusing an activation idempotency key is accepted only when suite instance,
  host profile, and the complete resolved application/package-version snapshot
  match.
- Resolved package snapshots and operation identity are immutable after
  creation. Operation updates compare-and-set the revision and atomically
  replace only opaque Core installation-reference children.
- Lifecycle command IDs are unique per tenant. Replay is accepted only when
  the persisted command fingerprint matches.
- A lifecycle transition updates the suite aggregate, its child references and
  the lifecycle audit record in one transaction. If the audit insert conflicts,
  the aggregate update rolls back with it.
- Lifecycle replay returns the current persisted suite aggregate associated
  with the original command, without applying the transition again.
- Audit metadata is secret-free and records actor, correlation, action,
  fingerprint, revision/status transition and configuration revision.

## Scope

Migration `V1__bos_suite_persistence.sql` does not mutate or cascade-delete
Core installation records. JDBC suite-instance, activation-operation and
lifecycle repositories are initial adapter implementations, not a
production-readiness claim. Initial suite aggregate creation, migration
execution wiring and PostgreSQL Testcontainers conformance tests remain
outstanding.
