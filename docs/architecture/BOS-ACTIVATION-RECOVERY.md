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

## Explicit operation recovery (B5.13)

A caller with the appropriate suite-activation permission can request recovery by the durable operation UUID, without possessing the original client idempotency key. The command carries no tenant identifier: the application resolves the tenant from the verified actor context, and the repository lookup is tenant-scoped under PostgreSQL RLS.

Recovery rechecks authorization, entitlement and configuration validity, then verifies that the persisted package snapshot contains exactly the selected application IDs. It does not consult the package resolver again and does not accept caller-supplied package data. Core requests use the same stable key derived from operation ID and application ID as ordinary activation, so retries converge on the same Core installation request.

This first explicit recovery increment handles operations in REQUESTED, INSTALLING or WAITING_FOR_ENABLEMENT while the suite is READY or ACTIVATING. FAILED operations are deliberately not silently retried: a later increment must define an explicit retry policy and audit semantics. Recovery does not create a BOSS scheduler or provisioning worker; Core owns durable provisioning and its worker/outbox.

## Bounded operator discovery (B5.14)

The activation operation repository exposes a tenant-scoped `findRecoverable` query for operations in `REQUESTED`, `INSTALLING` or `WAITING_FOR_ENABLEMENT`. The caller supplies an exclusive `updatedBefore` cutoff and a mandatory page size from 1 through 200. Results are ordered by oldest update time, then creation time and operation UUID, providing stable bounded work-queue pages. ACTIVE and FAILED operations are excluded.

The PostgreSQL adapter executes the query inside the trusted tenant transaction and relies on the forced tenant RLS policy in addition to an explicit tenant predicate. A partial index covers only recoverable statuses. The query is discovery only: it does not claim or lease operations, mutate operation state, schedule work or invoke Core. A future worker/operator workflow must define claim concurrency, authorization and audit semantics before processing discovered rows.

## Recovery lease coordination (B5.15)

BOSS now persists recovery claims independently from activation operations. A claim is keyed by tenant and operation, records an opaque operator identifier, a fresh fencing token, claim time and lease expiry, and is protected by forced tenant RLS. Claim acquisition locks the tenant-scoped operation row and succeeds only while its business status is recoverable and no unexpired claim exists. Competing operators therefore cannot both acquire the same live lease.

Lease expiry is inclusive: a lease is reclaimable when `lease_until <= now`. Every successful acquisition/reclaim must use a new fencing token. Renewal and release require the exact tenant, owner and fencing token, and renewal additionally requires a live lease and a still-recoverable operation. A stale owner cannot mutate a lease after expiry/reclaim. Claims do not change activation status, revision or `updated_at`; they are operational coordination metadata, not business progress.

The application layer now exposes `SuiteActivationRecoveryLeaseService` with claim, renew and release commands. It derives tenant and owner from the verified actor provider, loads the operation and suite instance within that tenant, and performs the suite activation authorization check before each lease mutation. Lease requests are bounded to 15 seconds through 5 minutes. Fencing tokens are generated server-side; callers supply the token only for renewal/release, never an owner or tenant identifier.

The application lease service authorizes claim, renewal and release. The claim-enforced `ClaimedSuiteActivationRecoveryService` is the operator/worker recovery entry point: it re-resolves the verified actor, rechecks suite authorization, and validates the exact tenant, owner, fencing token, live lease and recoverable operation status immediately before delegating to `ActivateSuiteService.recover`. Missing, expired, stale, cross-tenant, wrong-owner and terminal-operation claims fail closed. The lower-level recovery coordinator remains available for trusted internal replay paths; external operator/worker adapters should expose only the claim-enforced boundary.

B5.19 introduces narrow application ports for authorized live-claim validation and durable activation recovery. The claim-enforced service now depends on these ports rather than concrete service classes, allowing its dispatch boundary to be tested independently. Application tests verify that a valid claim dispatches exactly once with the persisted operation UUID, while absent/expired or otherwise invalid claims and authorization failures never invoke the recovery coordinator. Null commands are rejected before either boundary is called.

This is an entry-point lease guard, not a strict distributed execution fence. A lease can expire after validation while an asynchronous Core request is in flight. Core's stable operation/application idempotency key remains the downstream duplicate-request safeguard; this design does not claim that the fencing token is enforced by Core. No BOSS scheduler, provisioning worker or second Core installation state machine is introduced by this increment.

## Bounded recovery worker orchestration (B5.20)

The application layer now provides an explicit bounded recovery batch invocation. Discovery derives the tenant from verified actor context and delegates to the tenant-scoped, cutoff-bounded repository query. The worker processes the returned page sequentially: acquire an authorized lease, invoke only the claim-enforced recovery entry point with its fencing token, then release the lease on both success and failure. Operations already claimed by another worker are reported as skipped; recovery and release failures are surfaced as per-operation outcomes rather than aborting the remaining page.

The worker does not create threads, timers, schedulers or a hosted background process. A deployment adapter owns scheduling and invocation cadence. Batch size is bounded to 1..200 and lease duration remains bounded to 15 seconds..5 minutes. The current worker does not renew leases while a recovery call is in flight; deployments must size the lease for bounded execution. A later heartbeat increment should add host-managed periodic renewal and explicit lease-loss handling before using this worker for potentially long-running Core operations. Core remains the installation/provisioning authority.

## Remaining work

An audited FAILED-operation retry policy, concurrency-safe claiming/leases for multiple operators, and operational authorization adapters remain separate increments. Distributed transactions and automatic compensation are not claimed.
