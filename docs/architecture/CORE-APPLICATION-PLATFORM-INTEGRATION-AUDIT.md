# Core Application Platform Integration Audit

- **Status:** B0 source audit — findings recorded; integration contract not yet implemented.
- **Audited repository:** `andalus-ai/numu`
- **Audited branch:** `main`
- **Audited commit:** `4f3e160946b5ec8c53d5b788e414b69b404f6616`
- **Audit date:** 2026-12-29
- **Consumer:** `andalus-ai/numou-bos`

## 1. Executive decision

**Reuse Numou Core Application Platform as the authoritative application-package installation and runtime lifecycle. Do not implement a second installer, package resolver, tenant installation aggregate, provisioning outbox, worker, or redrive subsystem in BOSS.**

The live source tree contains a real, multi-module implementation. This is not merely an architecture proposal. However, the implementation is not yet a verified production dependency: the optional reactor is outside the default Core aggregator, and current source/CI evidence exposes a compile blocker in the PostgreSQL configuration adapter.

BOSS should own the customer-facing business-suite composition and lifecycle projection. It should translate a selected suite into references to one or more Core application packages, delegate each package installation to Core, and maintain its own suite-level orchestration state without copying Core installation state.

## 2. Verified Core implementation inventory

| Concern | Existing source evidence | BOSS disposition |
|---|---|---|
| Application package descriptor | `core/plugin/.../application/manifest/ApplicationManifest.java`; schema at `core/plugin/src/main/resources/META-INF/numou/application-v1alpha1.schema.json` | Reuse `platform.numou/v1alpha1`; do not define a competing application-manifest grammar. |
| Manifest validation | `ApplicationManifestValidator` and validator tests in `core/plugin` | Reuse through the trusted package catalog/host boundary. |
| Capability dependency resolution | `ApplicationCapabilityResolver`, provider/dependency models and tests in `core/plugin` | Reuse; BOSS validates suite-level composition separately, then relies on Core to resolve each application package against the tenant host profile. |
| Runtime composition | `ApplicationCompositionService`, `TrustedCapabilityRuntimeCatalog`, runtime coordinator and tests | Reuse trusted host registration. Descriptors must not load classes or execute package-supplied code. |
| Installation aggregate | `ApplicationInstallation`, `ApplicationInstallationStatus`, transition history in `application-platform-domain` | Core remains the source of truth for each tenant/application installation. |
| Installation request | `RequestApplicationInstallationHandler` checks actor authorization, verified package identity, compatibility and idempotency before persisting | BOSS calls the host/Core application installation use case; it must not write installation tables directly. |
| Durable provisioning | `ApplicationInstallationOutboxDispatcher`, outbox store, managed worker and PostgreSQL adapter | Reuse. Delivery is at-least-once; host provisioning must converge for the stable operation ID. |
| Lease/retry/recovery | PostgreSQL lease claims, heartbeat renewal, fencing, retry/backoff, terminal reconciliation and tests | Reuse. Never create a second BOSS lease or retry authority for Core installation work. |
| Operator inspection/redrive | `ApplicationInstallationOperationsService`, operator authorization port and PostgreSQL redrive audit | Reuse through host-authorized operations. BOSS may present a UI projection, not duplicate the redrive engine. |
| Configuration snapshots | `ApplicationConfigurationSnapshot`, configuration application handlers/store, PostgreSQL current/revision tables | Reuse for application-scoped configuration. BOSS suite configuration remains a separate suite-owned aggregate and maps validated values to application configuration commands. |
| Navigation contributions | Manifest navigation contribution and navigation handler | Reuse as an input to the host navigation composition; BOSS may add suite-level grouping and presentation. |
| Tenant isolation | Tenant-scoped APIs, explicit tenant predicates and transaction-local RLS context in PostgreSQL migrations/adapters | Use trusted tenant context from the host. Never accept a tenant ID as an authorization grant from a suite descriptor or client payload. |

### Module topology

The optional reactor is:

- `core/application-platform/application-platform-domain`
- `core/application-platform/application-platform-application`
- `core/application-platform/application-platform-postgres-adapter`

The aggregator is `core/application-platform/pom.xml`. It is **not listed in `core/pom.xml`**, so a normal Core build does not automatically build or include it. The repository has a dedicated `.github/workflows/application-platform.yml` workflow that selects the required Core prerequisites and verifies the optional reactor.

BOSS must declare the appropriate published Core Application Platform contracts/adapters as explicit dependencies for the deployment profile that enables application installation. Do not make every Numou deployment pay for this optional capability when it is not selected.

## 3. Descriptor boundary: application package versus business suite

The existing application manifest is a package-level contract. Its v1alpha1 schema includes:

- `apiVersion: platform.numou/v1alpha1` and `kind: Application`;
- stable application ID, version, publisher and display name;
- required and optional capability requirements with contract ranges;
- requested permissions;
- optional configuration schema reference/version;
- declarative navigation contributions tied to declared permissions.

It intentionally does not model a commercial/product suite, customer selection, suite plan, business workspace, suite-level lifecycle or a composition of multiple separately installed applications.

**BOSS therefore needs a distinct Suite Definition contract, not a replacement Application Manifest.**

A BOSS suite definition should reference immutable application package identities and version constraints, plus BOSS-owned composition metadata such as:

- suite ID, suite version, publisher/owner and lifecycle status;
- customer-selectable required and optional application package references;
- suite-level configuration schema and validated mapping to each application's configuration schema;
- suite-level capability requirements, compatibility constraints and explicit conflicts;
- suite experience/navigation grouping metadata;
- deployment profile constraints and a declarative activation policy.

It must not contain executable scripts, SQL, arbitrary class names, service URLs, database connection strings, permission grants or opaque provisioning instructions.

A suite instance should reference the Core installation IDs it requested and retain its own suite configuration revision, selection snapshot and orchestration status. Core installation status remains authoritative for each referenced application.

## 4. Gamelan integration finding

The current `core/workflow/.../GamelanWorkflowEngineAdapter.java` uses in-memory maps for definitions, executions and runtime state, and implements a local DAG scheduler. Its source documentation explicitly says the local scheduler exists so the framework can build without authenticated Gamelan artifacts.

The M2 descriptor/Gamelan architecture document also records Java baseline and artifact publication compatibility concerns and recommends a separately deployed workflow runtime behind a versioned integration contract until those concerns are resolved.

**Conclusion:** do not treat the class name as proof of production Gamelan integration or durable workflow execution. BOSS lifecycle orchestration may initially use its own durable state machine/outbox or an already verified Numou workflow contract. Human approvals, long-running negotiation and compensation should integrate with a genuinely durable workflow service when its public contract and runtime compatibility are verified. Do not make BOSS depend on the in-memory adapter for critical lifecycle guarantees.

## 5. Verification gaps and defects

### 5.1 Confirmed source compile defect

In `core/application-platform/application-platform-postgres-adapter/src/main/java/tech/kayys/numou/applicationplatform/postgres/PostgresApplicationConfigurationStore.java`, the successful branch of `save(...)` contains two consecutive return statements returning the same `SaveResult`. The second return is unreachable and causes Java compilation to fail.

This aligns with recent Application Platform PR/CI descriptions reporting an unreachable-statement error at this file. It is a Core-owned defect and should be fixed in `andalus-ai/numu`, not worked around or copied into BOSS.

### 5.2 Verification is not uniformly green

The repository has a dedicated Java 21 Application Platform workflow with separate jobs for plugin manifest/resolver tests, tenant installation/PostgreSQL tests and runtime-host tests. Recent PR descriptions report the Application Platform workflow blocked by the configuration-store compile error and, in another run, by an unrelated Maven parent-resolution failure before the module tests.

Do not claim the whole Application Platform is CI-green or production-ready until the current main branch passes its focused workflow, including PostgreSQL/Testcontainers tests. A passing plugin/runtime job does not imply the optional PostgreSQL reactor passed.

### 5.3 Documentation drift

Some milestone documents still describe earlier states (for example, M2 says runtime validation is not implemented, while validator source and tests now exist; M8 records a blocked workflow run). Treat source and current CI as evidence of implementation; update milestone status documents as part of the Core repair/verification work so the docs no longer contradict the code.

### 5.4 Gaps for BOSS integration

The Core package contract is not a complete BOSS product contract. The following must be specified by BOSS without duplicating Core:

1. Suite catalog publication, discovery and immutable versioning.
2. Suite-to-application package mapping and selection rules.
3. Suite-level compatibility validation across multiple application packages.
4. Customer entitlement/subscription check and actor/resource authorization as separate gates.
5. Suite activation orchestration across multiple Core installation IDs, including partial success, retry, compensation and reconciliation.
6. Suite configuration ownership and safe mapping to application configuration snapshots.
7. Suite-level upgrade planning across independently versioned application packages.
8. Suite suspension/archive semantics that never cascade-delete capability-owned business records or Core installation history.

## 6. Ownership and integration contract

| Responsibility | Authoritative owner |
|---|---|
| Application package identity/version/descriptor and package validation | Numou Core Plugin/Application Manifest |
| Capability provider compatibility and dependency resolution | Numou Core Plugin/Application Resolver |
| Trusted capability runtime registration/composition | Numou Core Runtime / host composition root |
| Tenant application installation aggregate and transitions | Numou Core Application Platform |
| Durable installation outbox, worker, leases, retries, dead letters and redrive | Numou Core Application Platform |
| Application-scoped configuration snapshot/history | Numou Core Application Platform |
| Business suite catalog, suite definition/version and customer module selection | Numou BOSS |
| Suite instance, suite configuration, selected package snapshot and suite orchestration projection | Numou BOSS |
| Subscription entitlement and commercial billing facts | Numou Finance / subscription-billing owner, via public contracts |
| Tenant context, person/organization identity and security policy | Numou Core Tenancy, Identity and Security owners |
| Business domain invariants/data/APIs | The corresponding Numou capability |
| Product UI and global design system | Alhambra; BOSS contributes product composition |

The following checks must remain distinct: suite is available in the catalog; customer is entitled to use it; actor is authorized to configure it; actor/resource is authorized for each operation; package is compatible with the tenant host; Sharia policy (if selected) is satisfied. A manifest permission request is not a permission grant.

## 7. Recommended BOSS implementation sequence

1. **B0 closeout — Core verification:** fix the Core compile blocker, run the focused Application Platform workflow, and reconcile stale milestone status documentation. Keep this work in `andalus-ai/numu`.
2. **B1 — Suite domain model:** define SuiteDefinition, SuiteVersion, SuiteApplicationReference, SuiteInstance, SuiteSelectionSnapshot and SuiteConfigurationRevision. Keep the model framework-neutral and suite-owned.
3. **B2 — Suite catalog and validator:** implement immutable suite catalog/versioning and validation against the existing application manifest/package contract. Reuse the Core resolver for package capability compatibility; add suite-level cross-package checks only where required.
4. **B3 — Suite activation orchestration:** define a durable BOSS state machine/outbox and adapter to Core installation operations. Persist each returned Core installation ID; support partial completion, retries and reconciliation without owning Core installation state.
5. **B4 — Business workspace composition:** compose suite navigation, configuration and experience using existing host/workspace contracts. Do not create a second Tenant, Organization or generic Workspace authority.
6. **B5 — Upgrade, suspension and archive:** plan versioned package changes, coordinate Core lifecycle operations, preserve business data and immutable histories.
7. **B6 — Syirkah BOSS SaaS integration:** integrate customer onboarding, entitlements, organization/venture context, audit and optional Sharia composition through their owning capabilities.

## 8. Acceptance gates before BOSS runtime integration

- [ ] Core Application Platform source compile defect is fixed in the Core repository.
- [ ] Focused Java 21 Application Platform workflow passes all jobs, including PostgreSQL/Testcontainers.
- [ ] Published artifact coordinates and versions for the optional Application Platform modules are confirmed from a clean consumer build.
- [ ] Host wiring provides trusted tenant and actor context, authorization, package catalog, provider catalog, provisioning adapter and host composition adapter.
- [ ] BOSS consumes public application-platform contracts only; no direct database access or internal Core implementation imports.
- [ ] Suite descriptor has explicit schema versioning and does not fork the Core application manifest.
- [ ] Multi-application suite activation has durable idempotency, partial-failure recovery and no data-destructive cascade behavior.
- [ ] Entitlement, actor authorization, resource authorization and package compatibility are independently tested.

## 9. Scope of this audit

This is a targeted source and architecture audit of the Application Platform, plugin manifest/resolver, runtime composition seams, relevant workflow adapter and catalog metadata. It is not a complete review of every Core module, published artifact repository, deployed database migration ledger, host application or Gamelan deployment. No BOSS Java implementation or runtime integration is claimed by this document.
