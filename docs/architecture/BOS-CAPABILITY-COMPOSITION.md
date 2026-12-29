# BOSS Capability Composition Contract

- **Status:** Draft architecture contract; not yet an implemented schema or public API.
- **Owner:** `andalus-ai/numou-bos`
- **Related owner:** Numou Core Application Platform in `andalus-ai/numu`

## 1. Contract goals

A suite is a versioned, declarative composition of capability applications. It is not a Maven dependency list, deployment manifest, permission grant, workflow definition or executable plugin.

The contract must be:
- deterministic and versioned;
- independent of deployment topology;
- explicit about required and optional dependencies;
- compatible with Core's application descriptor and capability resolver;
- safe to validate before any tenant-side effect;
- extensible without silently changing existing suite semantics.

## 2. Proposed conceptual model

| Concept | Meaning |
|---|---|
| SuiteId | Stable namespaced suite identity |
| SuiteVersion | Immutable SemVer version |
| PublisherId | Verified publisher identity |
| SuiteDefinition | Immutable metadata and composition rules |
| CapabilityApplicationRef | Application package ID and compatible package range |
| CapabilityRequirement | Required/optional capability application reference |
| SuiteInstanceId | Unique tenant-scoped configured suite instance |
| SuiteConfigurationRevision | Versioned customer configuration |
| InstallationReference | Core Application Platform installation identity and observed status |
| SuiteLifecycleStatus | BOSS-owned composition lifecycle, distinct from each Core installation status |

Avoid treating a business capability and its application package as the same identifier. A single capability may be packaged in different applications; one application may compose several capabilities.

## 3. Proposed suite descriptor (illustrative only)

This YAML is conceptual and is not an accepted production schema.

```yaml
apiVersion: bos.numou/v1alpha1
kind: BusinessSuite

metadata:
  id: com.example.retail-bos
  version: 1.0.0
  publisher: com.example
  name: Retail Business Suite
  description: Retail operations for a small or medium business

profile:
  industries: [retail]
  deploymentProfiles: [saas, dedicated, on-premise]

requires:
  applications:
    - id: com.numou.commerce-operations
      version: ^1.0.0
    - id: com.numou.finance-accounting
      version: ^1.0.0

optional:
  applications:
    - id: com.numou.customer-operations
      version: ^1.0.0
    - id: com.numou.analytics
      version: ^1.0.0

configuration:
  schema: retail-bos-config/v1

experience:
  navigationProfile: retail/v1
```

The BOSS suite descriptor is a distinct product-composition contract; it must not replace, fork or merge into Core's `platform.numou/v1alpha1` Application Manifest. Core's manifest describes one versioned application package and its capability requirements, requested permissions, configuration schema and navigation contributions. The BOSS descriptor describes a customer-selectable suite that may reference multiple Core application packages. It may define suite-level grouping, selection and cross-package constraints, but each package reference must resolve to an immutable application ID plus a package version range, and Core remains authoritative for validating that package and resolving its capability dependencies. BOSS must not create a competing grammar for the dependencies inside an application package.

## 4. Composition rules

1. Suite IDs and publisher ownership are stable; every change creates a new immutable suite version.
2. Every required application resolves to exactly one trusted, compatible package.
3. Optional applications may be absent; if present, they must be compatible.
4. Duplicate required/optional references and dependency cycles are rejected.
5. Suite dependencies do not grant permissions.
6. Requested permissions must be known to the host and approved by its policy; suite activation cannot grant them.
7. Application package compatibility is delegated to Core's resolver.
8. Suite-level constraints may add product policy, but cannot weaken Core compatibility, security or signature checks.
9. Configuration is validated against a versioned schema; upgrades require explicit migrations.
10. Secret values are external references resolved by the host's authorized secret service.
11. No arbitrary executable code, SQL, scripts, service URLs or database connection strings are accepted in the descriptor.
12. Descriptor evaluation is deterministic and produces an explainable resolution report.

## 5. Lifecycle boundary

BOSS owns the suite instance lifecycle, for example:

`DRAFT → VALIDATING → READY → ACTIVATING → ACTIVE`

with explicit `SUSPENDED`, `UPGRADE_PENDING`, `FAILED`, `ARCHIVING` and `ARCHIVED` states where justified.

Core owns each tenant application installation lifecycle. BOSS stores references and projections; it does not duplicate Core's installation aggregate, transitions, outbox, worker leases or redrive records.

Activation is complete only when:
- all required applications are installed/enabled in Core;
- required configuration is valid;
- entitlement checks pass;
- required permissions have been approved through the host's security process;
- the host has confirmed the suite can be exposed to authorized users.

Optional application failure should not silently mark a required suite as active if the customer explicitly selected that optional application as part of their enabled configuration. The lifecycle policy must distinguish template-optional from customer-selected-required-for-this-instance.

## 6. Cross-capability command and event context

Mutating commands should carry:
- trusted tenant context derived by the host;
- authenticated actor reference;
- correlation and causation identifiers;
- idempotency key/hash;
- suite instance and immutable suite version;
- expected aggregate revision where optimistic concurrency applies.

Do not accept tenant or actor identity as trusted fields from an untrusted client payload.

Events should include stable event identity, schema version, tenant scope, suite instance, suite version, aggregate revision, occurred-at timestamp and correlation/causation context. Avoid embedding secrets or unnecessary personal data.

## 7. Failure, retry and compensation

- BOSS records its own suite orchestration state and references Core installation outcomes.
- Core remains responsible for installation provisioning retries, dead letters and installation redrive.
- A BOSS retry reuses stable operation/idempotency identity and must not create duplicate installation requests.
- If a multi-application activation partially succeeds, BOSS records each installation reference and uses explicit compensation/disable operations only where supported by the owning host/capability contract.
- Uninstalling or archiving a suite does not delete business data or imply that every capability application can safely be removed.
- Terminal failures expose stable reason codes and correlation references, not secrets or raw exception text.

## 8. Required test vectors

- deterministic resolution independent of descriptor property ordering;
- missing/incompatible required package;
- absent optional package;
- duplicate package references;
- cycle detection;
- unknown permission and unauthorized permission approval;
- cross-tenant suite instance access;
- concurrent suite activation with the same idempotency key;
- same-key/same-command replay and conflicting key reuse;
- partial activation and recovery after process crash;
- Core installation status reconciliation;
- suite version upgrade with configuration migration;
- archive/uninstall preserving capability-owned business records;
- Sharia and non-Sharia suite profiles using the same neutral composition engine.
