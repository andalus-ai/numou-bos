package tech.kayys.numou.bos.postgres;

/** Raised when an optimistic revision or idempotency invariant is violated. */
public final class PersistenceConflictException extends RuntimeException {
    public PersistenceConflictException(String message) {
        super(message);
    }
}
