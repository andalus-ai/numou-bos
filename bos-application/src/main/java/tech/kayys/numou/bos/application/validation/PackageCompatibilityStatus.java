package tech.kayys.numou.bos.application.validation;

public enum PackageCompatibilityStatus {
    COMPATIBLE,
    PACKAGE_NOT_FOUND,
    VERSION_CONSTRAINT_UNSATISFIED,
    CAPABILITY_UNRESOLVED,
    HOST_PROFILE_UNSUPPORTED
}
