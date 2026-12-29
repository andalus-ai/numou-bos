# B2 — Suite Catalog and Composition Validation

## Scope

B2 adds the BOSS application boundary for reading published suite versions and validating a customer selection before any provisioning is requested. It does not add persistence, HTTP APIs, entitlements, authorization, or installation orchestration.

## Catalog contract

`SuiteCatalog` is a read-only port:
- `findPublished(suiteId, version)` resolves an exact immutable published version.
- `findLatestPublished(suiteId)` resolves the latest published version, never a draft or deprecated version.

Implementations must enforce publisher/catalog visibility policy and must not mutate published definitions. A persistence adapter and publisher authorization use case are deliberately deferred.

## Composition validation

`SuiteCompositionValidationService`:
1. Requires a published suite definition.
2. Keeps every required application in the selection.
3. Accepts only optional application IDs declared by that exact suite version.
4. Rejects duplicate/blank/unknown optional selections with stable issue codes.
5. Delegates every selected application package and host-profile compatibility check to `ApplicationPackageCompatibilityPort`.
6. Returns a deterministic, immutable report; it has no provisioning side effects.

The compatibility port is the integration seam for Numou Core's trusted package catalog, application-manifest validator and capability resolver. BOSS does not parse the Core `platform.numou/v1alpha1` manifest, interpret capability ranges, select providers or resolve transitive dependencies.

## Stable validation issue codes

- `SUITE_NOT_PUBLISHED`
- `INVALID_OPTIONAL_SELECTION`
- `DUPLICATE_OPTIONAL_SELECTION`
- `OPTIONAL_APPLICATION_NOT_OFFERED`
- `APPLICATION_PACKAGE_NOT_FOUND`
- `APPLICATION_VERSION_INCOMPATIBLE`
- `APPLICATION_CAPABILITY_UNRESOLVED`
- `HOST_PROFILE_UNSUPPORTED`

All current issues are errors. Warning-level issues are supported by the report contract for later advisory checks; they do not authorize activation.

## Separate gates

A successful composition report proves only that the selected suite packages are structurally compatible with the host profile through the Core boundary. It does not prove:
- customer subscription/entitlement;
- actor authorization to configure or activate the suite;
- resource authorization for downstream operations;
- tenant identity or tenant isolation;
- configuration values satisfy suite/application schemas;
- Sharia policy applicability or approval;
- package installation or activation success.

These remain separate checks owned by their authoritative capabilities and later BOSS orchestration.

## Deliberate limitations

The current suite definition does not yet expose suite-level package conflicts, deployment-profile declarations, requested permission aggregation or configuration mapping rules. Do not infer these from package manifests or add an independent Core resolver. Add explicit versioned suite metadata and corresponding validation only when its ownership/contract is designed. B3 will add activation orchestration against Core installation operations after the Core dependency is verified.
