# BOSS Suite Domain Model

- **Milestone:** B1 — initial framework-neutral domain foundation
- **Status:** Initial implementation committed; build/test execution still required
- **Module:** `numou-bos-domain`

## 1. Model boundaries

BOSS has two separate domain lifecycles:

1. **Suite definition lifecycle** — a publisher authors, publishes and eventually deprecates an immutable suite version.
2. **Suite instance lifecycle** — a tenant adopts a particular suite version, selects optional applications, configures it and coordinates its activation.

The suite domain does not own application package manifests, capability resolution, tenant identity, application installation state, subscription entitlements, actor authorization or business capability data.

## 2. Aggregate and value-object inventory

| Type | Responsibility |
|---|---|
| `SuiteDefinition` | Publisher-owned template: stable suite ID, immutable version, required/optional Core application references, configuration schema reference and publication status. |
| `SuiteId` | Stable identity shared by versions of a suite. |
| `SuiteVersion` | Semantic version of one immutable suite definition. |
| `PublisherId` | Stable publisher namespace; not an authenticated principal or proof of publisher verification. |
| `SuiteApplicationReference` | Application package ID and version constraint, interpreted by Core's trusted resolver. |
| `SuiteInstance` | Tenant-scoped adoption of one suite version, with current selection/configuration revision and Core installation references. |
| `SuiteInstanceId` | Stable identity of the tenant's suite instance. |
| `SuiteSelectionSnapshot` | Immutable exact selection of required and selected optional applications for one instance. |
| `SelectedSuiteApplication` | Application reference plus requiredness for this instance. |
| `SuiteConfigurationRevision` | Immutable configuration metadata: schema, digest and external configuration reference. Payload and secrets are not stored in the aggregate. |
| `CoreInstallationReference` | Opaque application ID + Core installation ID reference. It contains no copied Core installation state. |

## 3. Invariants implemented

- A suite definition requires at least one application package.
- Required and optional application references cannot overlap or duplicate each other.
- Optional selections must be offered by the selected definition.
- A selection snapshot is immutable, revisioned and records requiredness as selected for that instance.
- A suite instance is scoped by the canonical Foundation `TenantId`.
- Core installation references must correspond to selected applications and cannot duplicate an application reference.
- Recording the same Core installation reference again is idempotent; recording a different installation for the same application is rejected.
- A suite cannot become active until the orchestration boundary has recorded a Core installation reference for every selected application. The orchestration boundary must separately confirm each referenced Core installation is enabled before invoking the domain transition.
- Configuration revisions increase monotonically; the aggregate stores only schema/digest/reference metadata, not secret values or raw configuration.
- Archiving preserves Core installation references and all suite-owned identity/history. It does not uninstall applications or delete capability-owned business records.
- State transitions return new immutable aggregate values and increment the aggregate revision.

## 4. Lifecycle

### Definition

`DRAFT → PUBLISHED → DEPRECATED`

Published definition content and package references are immutable. A changed composition is a new `SuiteVersion` under the same `SuiteId`. Deprecation prevents new selection according to catalog policy; it does not erase existing suite instances.

### Instance

`DRAFT → VALIDATING → READY → ACTIVATING → ACTIVE`

Additional controlled transitions:

- `ACTIVE → SUSPENDED → ACTIVE`
- `ACTIVE | SUSPENDED → UPGRADE_PENDING`
- `VALIDATING | ACTIVATING | UPGRADE_PENDING | ARCHIVING → FAILED`
- `FAILED → VALIDATING` for operator/application retry
- `DRAFT | READY | SUSPENDED | FAILED → ARCHIVING → ARCHIVED`

This is an initial domain lifecycle, not the final orchestration workflow. Later milestones must add durable commands, idempotency records, outbox/inbox delivery, authorization and operator recovery in the application layer.

## 5. Core Application Platform integration

BOSS stores only `CoreInstallationReference(applicationId, installationId)`. Core remains authoritative for installation status, transition history, provisioning attempts, leases, outbox delivery, terminal failure and redrive.

BOSS activation must query/observe Core through its public host/application contract and verify all selected applications are enabled before calling `SuiteInstance.activate`. Merely having an installation ID is not proof of successful installation.

The domain deliberately avoids importing Core Application Platform internal classes. The application adapter in a later milestone will map Core public identifiers to this opaque reference.

## 6. Intentionally deferred

- Version-range parsing/resolution; delegated to Core's package resolver.
- Cross-application compatibility, conflicts and host-profile validation.
- Subscription entitlement, actor authorization and resource authorization.
- Configuration schema validation and secret resolution.
- Durable suite orchestration, idempotency, outbox, retries, compensation and reconciliation.
- Upgrade target/version transition and migration plan.
- Deployment profiles, workspace/navigation composition and marketplace publishing.
- Sharia-specific policy; it remains an optional composition from owning capabilities.

## 7. Build and verification

The module uses the shared Numou Maven parent and canonical `numou-foundation` domain artifact. It targets the repository's Java 21 baseline and has JUnit domain tests.

**Verification status:** source and POMs were committed and inspected through GitHub. A Maven build and test run has not been executed in this environment; do not treat this milestone as CI-verified until the BOSS reactor builds against the published Numou parent/Foundation artifacts and all domain tests pass.
