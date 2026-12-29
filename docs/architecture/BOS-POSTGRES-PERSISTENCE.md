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
- Lifecycle command IDs are unique per tenant and must be replayed only when
  the persisted command fingerprint matches.
- Lifecycle state and audit insert belong in one transaction.
- Child snapshots are replaced only as part of an aggregate transaction.

## Scope

Migration `V1__bos_suite_persistence.sql` does not mutate or cascade-delete
Core installation records. This schema is groundwork, not a claim that JDBC
repository adapters are already production-ready; adapter implementations and
PostgreSQL Testcontainers conformance tests remain the next step.
