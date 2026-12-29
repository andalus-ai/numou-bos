# BOSS Activation Recovery and Replay

## Purpose

B5.1 closes a crash-consistency gap in the B3 activation coordinator. BOSS persists its suite projection and its activation operation independently; a process can stop after the suite instance is committed as `ACTIVE` but before the operation record is committed as `ACTIVE`.

## Recovery contract

On an idempotent activation replay:

1. Resolve the verified actor and tenant from host context.
2. Recheck resource authorization, entitlement and configuration validity.
3. Resolve the selected application set through the Core compatibility boundary.
4. Load or create the durable operation using the tenant-scoped idempotency key.
5. Verify that the operation belongs to the same tenant, suite instance, idempotency key and host profile.
6. If the suite projection is already `ACTIVE`, reconcile every opaque Core installation reference from the suite instance into the operation record. Each operation update uses optimistic revision persistence.
7. Ask Core whether every referenced installation is still enabled.
8. Only after that authoritative check, complete the operation as `ACTIVE` and return a replay result.

The reconciliation is idempotent: an identical reference is a no-op; a conflicting reference for the same application is rejected. It repairs the specific crash window without copying Core installation state into BOSS.

## Ownership and consistency

- The BOSS suite instance is authoritative only for the BOSS composition and its opaque installation references.
- The activation operation is authoritative only for BOSS orchestration progress and idempotency.
- Core remains authoritative for installation identity and enabled state.
- The suite and operation repositories are not assumed to share a transaction. Recovery is therefore explicit and replayable.
- A suite projection marked `ACTIVE` while Core reports a referenced installation disabled fails closed; BOSS does not silently reactivate or rewrite Core state.

## Verified recovery behavior

B5.12 service-level tests exercise the two critical replay outcomes: (1) an ACTIVE suite with a lagging operation record is reconciled from the suite's opaque installation references, checked against Core, and completed without issuing another installation request; (2) if Core reports a referenced installation disabled, replay fails closed and does not mark the operation ACTIVE. The test boundary uses in-memory ports; PostgreSQL persistence and Core transport behavior are verified separately at their respective adapter boundaries.

## Remaining work

This milestone does not implement database adapters, distributed transactions, a reconciliation scheduler, Core transport adapters, or automatic compensation. Repository adapters must enforce atomic uniqueness for `(tenantId, idempotencyKeyHash)` and optimistic revision checks. A later adapter contract suite must exercise these guarantees against the selected persistence technology.
