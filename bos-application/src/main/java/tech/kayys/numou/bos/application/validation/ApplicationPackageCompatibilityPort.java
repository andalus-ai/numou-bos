package tech.kayys.numou.bos.application.validation;

import tech.kayys.numou.bos.domain.model.SuiteApplicationReference;

/**
 * Boundary to Numou Core's trusted package catalog, manifest validator and capability resolver.
 * BOSS does not parse package manifests or implement capability/version resolution.
 */
@FunctionalInterface
public interface ApplicationPackageCompatibilityPort {
    PackageCompatibilityResult validate(SuiteApplicationReference application, String hostProfile);
}
