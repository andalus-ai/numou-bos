package tech.kayys.numou.bos.postgres;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

import javax.sql.DataSource;
import java.util.Objects;

/**
 * Explicit entry point for applying BOSS PostgreSQL schema migrations.
 *
 * <p>This runner is deliberately not invoked by repository constructors or
 * application startup. Deployments decide when migrations run and should use
 * a database role with the minimum DDL privileges required. Runtime request
 * roles should not receive schema-management privileges.</p>
 */
public final class BosPostgresMigrationRunner {
    private static final String MIGRATION_LOCATION = "classpath:db/migration";

    private final DataSource dataSource;

    public BosPostgresMigrationRunner(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    /**
     * Validates and applies all pending BOSS PostgreSQL migrations.
     * Flyway serializes concurrent migration attempts and records checksums.
     */
    public MigrateResult migrate() {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(MIGRATION_LOCATION)
                .load()
                .migrate();
    }
}
