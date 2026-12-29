# B4 — Business Workspace Composition

## Purpose

B4 defines the BOSS-owned product projection used by a host application to compose a business workspace from one or more installed Numou applications. It supports both a suite-backed workspace and a focused application workspace (for example, an accounting-only workspace).

The projection is intentionally framework-neutral. Alhambra and the host application decide how to render it; BOSS does not define a parallel UI component system or arbitrary page builder.

## Ownership boundaries

- BOSS owns product-level composition: which installed applications contribute navigation entries, their stable ordering/grouping, localization keys, route identifiers and optional visibility-policy references.
- Numou Core Application Platform remains authoritative for package identity, compatibility, installation lifecycle and installation status.
- The host's generic Workspace capability owns workspace identity, membership and lifecycle.
- Tenancy owns tenant context. Identity owns people and organizations. Venture owns venture identity and lifecycle.
- Security and the owning capability authorize every resource operation. Navigation visibility is not authorization.
- Alhambra owns responsive UI primitives and visual design.

BusinessWorkspaceComposition is a versioned BOSS projection, not a canonical workspace aggregate. It stores opaque references to the host workspace, optional suite instance, and canonical organization/venture contexts. BOSS does not create replacement organization, venture, membership or workspace entities.

## Composition contract

A composition contains:
- a BOSS composition identity and optimistic revision;
- the tenant from trusted host context;
- an opaque host workspace reference;
- an optional suite-instance reference (absent for focused application composition);
- zero or more opaque canonical context references (ORGANIZATION, VENTURE, HOST_WORKSPACE);
- installed application entries referencing opaque Core installation IDs;
- stable localization keys, route keys, group keys, order and optional visibility-policy keys.

Entries are sorted deterministically by group, order and application ID. Duplicate application IDs, route keys and context references are rejected. Route keys are identifiers, not executable URLs. Policy keys are inputs to host policy evaluation and never grant access.

## Security and projection rules

1. Resolve tenant and actor from verified host context; callers cannot select a tenant.
2. Resolve the host workspace and its membership/context through their canonical owners.
3. Check workspace/resource authorization before returning a composition.
4. Include only applications whose Core installation references are valid and enabled according to Core's authoritative query contract.
5. Apply navigation visibility policy as a presentation filter only. Every capability still enforces authorization on its own commands and queries.
6. Never infer access from a hidden/visible navigation item.
7. Preserve business records when an application is removed from a composition; suite/application removal is not a data deletion command.
8. Treat organization and venture references as context selectors, not as claims that the actor is authorized for those resources.

## Current implementation

B4 introduces the immutable domain projection and its invariants. It deliberately does not add host-workspace persistence, membership, authorization, Core installation query adapters, HTTP endpoints, or Alhambra UI. Those integrations must consume public contracts from the owning modules and must not reach into their persistence models.

## Acceptance criteria

- A suite-backed composition can expose multiple installed applications.
- A focused application can be composed without manufacturing a suite instance.
- Canonical tenant/workspace/organization/venture identities remain references.
- Navigation ordering is deterministic and route identifiers are unique.
- Visibility metadata cannot be interpreted as an authorization grant.
- Removing an entry does not delete the capability's business data.
- The same projection can be rendered by Alhambra on mobile, desktop and web without BOSS depending on Flutter or UI widgets.
