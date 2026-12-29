# Numou BOSS — Architecture Foundation

- **Status:** Architecture baseline with B1 suite domain, B2 catalog validation, B3 activation orchestration contracts and initial B4 workspace composition model implemented.
- **Repository:** `andalus-ai/numou-bos`
- **Product target:** Syirkah.com / Syirkah BOSS
- **Platform foundation:** `andalus-ai/numu`
- **UI foundation:** `andalus-ai/alhambra`

## 1. Purpose

Numou BOSS is the reusable business-operating product composition capability. It lets a customer select, configure and operate a coherent business application assembled from independently owned Numou capabilities.

BOSS should support:
- a complete business suite (for example retail, grocery, supplier, logistics or manufacturing);
- a focused capability application (for example accounting, HRIS or support);
- a customer-defined combination of capabilities;
- multiple organizations, ventures, branches and operational workspaces under authorized relationships;
- SaaS as the initial delivery model, without making the business model or domain dependent on SaaS;
- future dedicated, standalone, modular-monolith, distributed and on-premise deployments.

BOSS is not itself an ERP domain and must not absorb Finance, Commerce, Workforce, Project, Asset, Partnership, Syirkah or other business capability logic.

## 2. Critical distinction: Core Application Platform vs BOSS

Numou Core contains an optional Application Platform reactor with domain, application and PostgreSQL adapter modules. The B0 source audit is recorded in [Core Application Platform Integration Audit](CORE-APPLICATION-PLATFORM-INTEGRATION-AUDIT.md). BOSS must consume this platform through public contracts; it must not recreate it. The source is substantial but not yet an accepted production dependency: the audit records a PostgreSQL configuration adapter compile blocker, incomplete focused CI evidence and an optional reactor that is not part of the default Core aggregator.

| Responsibility | Canonical owner |
|---|---|
| Generic application package identity, version and descriptor | Numou Core Application Platform |
| Capability contract compatibility and dependency resolution | Numou Core Application Platform |
| Generic tenant application installation aggregate and lifecycle | Numou Core Application Platform |
| Durable installation transitions, idempotency and outbox | Numou Core Application Platform |
| Generic provisioning worker and terminal failure recovery | Numou Core Application Platform |
| Tenant-scoped installation inspection and audited redrive | Numou Core Application Platform |
| Tenant lifecycle and tenant context | Numou Core Tenancy |
| Person, organization and party identity | Numou Identity |
| Authentication, authorization, policy enforcement | Numou Security |
| Subscription, billing, payment and accounting semantics | Numou Finance / canonical subscription owner |
| BOSS business suite catalogue and suite templates | Numou BOSS |
| BOSS product configuration and customer-facing module selection | Numou BOSS |
| Business application portfolio and suite lifecycle projection | Numou BOSS, referencing Core installation state |
| BOSS workspace composition and product navigation model | Numou BOSS, using host/UI contracts |
| Domain invariants and business records | Owning business capabilities |
| Visual components and responsive UI | Alhambra and product application |

Use the audit's source and verification findings as the current BOSS integration baseline. Recheck Core source, focused CI, artifact publication and host wiring before consuming it in a production deployment. Core ownership does not imply that every optional module is enabled or production-ready.

## 3. Core BOSS concepts

### 3.1 Business application

A configured product instance that presents a coherent business outcome. It references a versioned suite definition and a set of installed capability applications.

### 3.2 Suite definition

A publisher-controlled, versioned template describing:
- suite identity, purpose, audience and supported business profile;
- required and optional capability application packages;
- capability contract constraints;
- configuration schema references;
- declared permission requirements;
- dependency and incompatibility constraints;
- optional navigation and experience contributions;
- supported deployment/runtime profiles;
- upgrade and migration compatibility policy.

A suite definition is declarative metadata, not executable code and not a new source of business truth.

### 3.3 Suite instance

A tenant-scoped selection of a suite definition and version, with customer configuration, selected optional capabilities, lifecycle state and references to Core Application Platform installation IDs.

### 3.4 Business workspace

The product-facing operating context through which authorized people access one or more business applications, organizations and ventures. A workspace is not a replacement for the canonical Tenant, Organization, Venture or generic Workspace domain.

### 3.5 Capability application

A packaged application composition that exposes one or more business capabilities through the Core Application Platform. A capability ID is not a Maven coordinate, repository name or deployment instruction.

## 4. Product and domain boundaries

BOSS may compose, but does not own, these capabilities:

- Partnership and Contract;
- Venture and Syirkah;
- Finance and Sharia Accounting extensions;
- Workforce;
- Commerce and Supply Chain;
- Project and Asset;
- Governance and Sharia policy;
- Analytics;
- Document, Notification, Support and other operational capabilities.

Examples:
- Syirkah BOSS composes Partnership, Contract, Venture, Syirkah, Finance, Governance, Document and Analytics.
- Retail BOSS composes Commerce, Supply Chain, Finance, Customer and Analytics.
- HRIS BOSS composes Workforce and the required identity/security/document integrations.
- Accounting BOSS composes Finance accounting capabilities without requiring Syirkah.
- Logistics BOSS composes Logistics, Mobility, Workforce, Finance and relevant commerce integrations.

A business suite must not force-install every Numou capability. Required dependencies are explicit; optional capabilities remain optional.

## 5. Neutrality and Sharia composition

BOSS is neutral by default. A customer may choose Sharia-specific capabilities and policies when their business requires them.

Sharia behavior belongs in its owning capabilities, including Syirkah arrangements, Sharia accounting extensions, Sharia policy/review and applicable commercial-finance arrangements. BOSS can expose a Sharia-oriented suite profile and coordinate its required packages, but it must not hardcode akad rules, profit allocation, accounting treatment or religious rulings.

Policy versions, applicability, effective dates, approvals and review evidence must remain traceable in their authoritative capabilities.

## 6. Lifecycle overview

Target business lifecycle:

1. Discover suite templates and available capability applications.
2. Select a suite or create a custom composition.
3. Validate required/optional dependencies and compatibility against the host runtime profile.
4. Evaluate subscription entitlements, policy constraints and actor authorization independently.
5. Collect and validate tenant-scoped configuration.
6. Request capability application installation through Core Application Platform.
7. Track provisioning through durable Core installation state.
8. Activate the BOSS suite only when required installations are enabled and required host checks pass.
9. Operate the suite; allow authorized optional capability additions/removals and configuration changes.
10. Upgrade suite definition and capability packages through explicit compatibility and migration plans.
11. Suspend, archive or retire the suite without deleting capability-owned business records.

BOSS should keep a projection of suite composition and installation references; Core remains authoritative for generic installation state. A distributed workflow spanning approvals, provisioning and compensation should use the platform's approved workflow integration rather than an in-process ad hoc scheduler.

## 7. Non-functional requirements

- Tenant isolation is enforced by the trusted host, Core Tenancy and persistence adapters.
- Authorization is checked at every command/query boundary; hidden navigation is not security.
- Every mutating operation carries actor, tenant, correlation and idempotency context where applicable.
- Suite and package definitions are immutable by version; changes publish a new version.
- Configuration is schema-versioned and migration-aware.
- Secret values are stored only by the authoritative secret service; BOSS stores opaque references.
- Installation and suite lifecycle changes are auditable and recoverable.
- Cross-capability events are versioned, tenant-scoped and delivered with explicit idempotency semantics.
- No universal transaction across capability databases is assumed.
- Data export, retention, deletion and legal holds are coordinated with the owning capabilities.
- Observability distinguishes suite orchestration failures from capability business failures.

## 8. Initial bounded implementation sequence

1. **B0 — Contract and ownership audit:** inspect Core M1–M8 live code, descriptor schema, resolver, installation lifecycle, adapters and workflows; map what BOSS can call today.
2. **B1 — BOSS suite model:** define suite definition, suite version, suite instance, selected capability references and lifecycle invariants. No installer duplication. Initial framework-neutral domain module and tests are now committed; see [Suite Domain Model](BOS-SUITE-DOMAIN-MODEL.md) and [Suite Catalog and Validation](BOS-SUITE-CATALOG-VALIDATION.md).
3. **B2 — Suite catalog and validation:** publish/read trusted suite definitions and validate composition against Core's resolver contract.
4. **B3 — Suite selection and activation orchestration:** authorize, check entitlement, validate configuration and delegate installations to Core. Initial durable operation model and application coordinator are committed; persistence/Core adapters and reconciliation worker remain.
5. **B4 — Business workspace composition:** expose tenant-authorized workspace/navigation projections using Alhambra-facing contracts.
6. **B5 — Operations:** suite upgrades, optional module changes, suspension, archive, export and operator-safe reconciliation.
7. **B6 — Product integration:** Syirkah BOSS SaaS onboarding, subscription/entitlement integration and selected business suites.

Do not start with a generic plugin marketplace, visual app builder or arbitrary extension runtime. Those are later product/distribution capabilities after the declarative composition contract is proven.

### Current milestone status

- **B0:** source/contract audit documented; Core PostgreSQL adapter compile blocker and focused CI verification remain upstream gates.
- **B1:** initial domain model, Maven domain module and JUnit tests committed. B1/B2 reactor CI run #17 passed.
- **B2:** read-only catalog port, Core compatibility port, suite selection validation service, stable issue codes, deterministic validation report and unit tests committed. Catalog persistence remains deferred.
- **B3:** durable activation operation model, tenant-scoped orchestration ports, separate authorization/entitlement/configuration gates, Core package-resolution and installation delegation contracts, idempotent request keys, partial-progress recovery and Core enablement gate committed. Database/Core adapters and reconciliation worker remain deferred.
- **B4:** immutable business workspace composition projection and domain invariants committed. Host workspace persistence, membership/authorization integration, Core enabled-installation projection adapter, endpoints and Alhambra UI remain deferred.
- **B5:** initial application contracts for suspend/resume/archive/configuration updates, command replay, optimistic concurrency and atomic audit persistence are implemented. Database adapters, API wiring, package upgrades, optional application changes, export and operator reconciliation remain deferred.
- **B6:** product integration not started.

## 9. Acceptance criteria for the first implementation

- BOSS can describe a versioned suite without copying business capability models.
- A suite resolves required and optional capability packages deterministically.
- Incompatible or missing required dependencies fail before installation.
- A tenant suite instance cannot select or impersonate another tenant.
- Subscription entitlement and actor authorization are evaluated independently.
- Core installation IDs and lifecycle states are referenced, not duplicated as authoritative records.
- Retrying a suite activation does not duplicate installations or host side effects.
- Removing a suite does not cascade-delete business data.
- A Sharia suite can be composed without making generic BOSS or Numou Core Sharia-specific.
- Unit and contract tests prove the ownership and lifecycle invariants.
