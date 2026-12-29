package tech.kayys.numou.bos.postgres;

/** Infrastructure failure raised by the BOSS PostgreSQL adapter. */
public final class JdbcPersistenceException extends RuntimeException {
    public JdbcPersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
