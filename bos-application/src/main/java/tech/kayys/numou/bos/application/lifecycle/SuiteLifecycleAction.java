package tech.kayys.numou.bos.application.lifecycle;

/** Explicit product-level operations; these never uninstall Core applications. */
public enum SuiteLifecycleAction {
    SUSPEND,
    RESUME,
    ARCHIVE,
    UPDATE_CONFIGURATION
}
