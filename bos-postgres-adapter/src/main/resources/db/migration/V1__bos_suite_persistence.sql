-- BOSS-owned suite state. Core application installations remain external opaque references.
CREATE TABLE bos_suite_instances (
    id UUID NOT NULL, tenant_id UUID NOT NULL, suite_id UUID NOT NULL,
    suite_version VARCHAR(128) NOT NULL,
    lifecycle_status VARCHAR(32) NOT NULL CHECK (lifecycle_status IN ('DRAFT','VALIDATING','READY','ACTIVATING','ACTIVE','SUSPENDED','UPGRADE_PENDING','FAILED','ARCHIVING','ARCHIVED')),
    revision BIGINT NOT NULL CHECK (revision >= 1),
    selection_revision BIGINT NOT NULL CHECK (selection_revision >= 1),
    selection_captured_at TIMESTAMPTZ NOT NULL,
    configuration_revision BIGINT NOT NULL CHECK (configuration_revision >= 1),
    configuration_schema_ref TEXT NOT NULL CHECK (length(trim(configuration_schema_ref)) > 0),
    configuration_content_digest TEXT NOT NULL CHECK (length(trim(configuration_content_digest)) > 0),
    configuration_external_ref TEXT NOT NULL CHECK (length(trim(configuration_external_ref)) > 0),
    configuration_created_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CHECK (updated_at >= created_at),
    CHECK (configuration_created_at <= updated_at)
);
CREATE INDEX ix_bos_suite_instances_tenant_status ON bos_suite_instances (tenant_id, lifecycle_status, updated_at DESC, id);

CREATE TABLE bos_suite_selected_applications (
    tenant_id UUID NOT NULL, suite_instance_id UUID NOT NULL,
    application_id VARCHAR(180) NOT NULL, version_constraint TEXT NOT NULL, required BOOLEAN NOT NULL,
    selection_position INTEGER NOT NULL CHECK (selection_position >= 0),
    PRIMARY KEY (tenant_id, suite_instance_id, application_id),
    UNIQUE (tenant_id, suite_instance_id, selection_position),
    FOREIGN KEY (tenant_id, suite_instance_id) REFERENCES bos_suite_instances (tenant_id, id) ON DELETE RESTRICT
);
CREATE TABLE bos_suite_installation_references (
    tenant_id UUID NOT NULL, suite_instance_id UUID NOT NULL,
    application_id VARCHAR(180) NOT NULL, core_installation_id TEXT NOT NULL CHECK (length(trim(core_installation_id)) > 0),
    PRIMARY KEY (tenant_id, suite_instance_id, application_id),
    FOREIGN KEY (tenant_id, suite_instance_id, application_id)
        REFERENCES bos_suite_selected_applications (tenant_id, suite_instance_id, application_id) ON DELETE RESTRICT
);

CREATE TABLE bos_suite_activation_operations (
    id UUID NOT NULL, tenant_id UUID NOT NULL, suite_instance_id UUID NOT NULL,
    idempotency_key_sha256 CHAR(64) NOT NULL CHECK (idempotency_key_sha256 ~ '^[a-f0-9]{64}$'),
    host_profile TEXT NOT NULL CHECK (length(trim(host_profile)) > 0),
    operation_status VARCHAR(32) NOT NULL CHECK (operation_status IN ('REQUESTED','INSTALLING','WAITING_FOR_ENABLEMENT','ACTIVE','FAILED')),
    revision BIGINT NOT NULL CHECK (revision >= 1), failure_code VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT uq_bos_activation_idempotency UNIQUE (tenant_id, idempotency_key_sha256),
    FOREIGN KEY (tenant_id, suite_instance_id) REFERENCES bos_suite_instances (tenant_id, id) ON DELETE RESTRICT,
    CHECK (updated_at >= created_at),
    CHECK ((operation_status = 'FAILED' AND failure_code ~ '^[A-Z][A-Z0-9_]{1,119}$') OR (operation_status <> 'FAILED' AND failure_code IS NULL))
);
CREATE INDEX ix_bos_activation_operations_instance ON bos_suite_activation_operations (tenant_id, suite_instance_id, created_at DESC);
CREATE TABLE bos_suite_activation_packages (
    tenant_id UUID NOT NULL, operation_id UUID NOT NULL, application_id VARCHAR(180) NOT NULL, package_version VARCHAR(256) NOT NULL,
    PRIMARY KEY (tenant_id, operation_id, application_id),
    FOREIGN KEY (tenant_id, operation_id) REFERENCES bos_suite_activation_operations (tenant_id, id) ON DELETE RESTRICT
);
CREATE TABLE bos_suite_activation_installation_references (
    tenant_id UUID NOT NULL, operation_id UUID NOT NULL, application_id VARCHAR(180) NOT NULL,
    core_installation_id TEXT NOT NULL CHECK (length(trim(core_installation_id)) > 0),
    PRIMARY KEY (tenant_id, operation_id, application_id),
    FOREIGN KEY (tenant_id, operation_id, application_id)
        REFERENCES bos_suite_activation_packages (tenant_id, operation_id, application_id) ON DELETE RESTRICT
);

CREATE TABLE bos_suite_lifecycle_audit (
    tenant_id UUID NOT NULL, command_id UUID NOT NULL, suite_instance_id UUID NOT NULL,
    actor_id VARCHAR(200) NOT NULL CHECK (length(trim(actor_id)) > 0),
    correlation_id VARCHAR(200) NOT NULL DEFAULT '',
    action VARCHAR(40) NOT NULL CHECK (action IN ('SUSPEND','RESUME','ARCHIVE','UPDATE_CONFIGURATION')),
    command_fingerprint CHAR(64) NOT NULL CHECK (command_fingerprint ~ '^[a-f0-9]{64}$'),
    from_revision BIGINT NOT NULL CHECK (from_revision >= 1), to_revision BIGINT NOT NULL CHECK (to_revision > from_revision),
    from_status VARCHAR(32) NOT NULL, to_status VARCHAR(32) NOT NULL,
    configuration_revision BIGINT NOT NULL CHECK (configuration_revision >= 1), occurred_at TIMESTAMPTZ NOT NULL,
    result_revision BIGINT NOT NULL CHECK (result_revision > from_revision),
    result_status VARCHAR(32) NOT NULL,
    result_updated_at TIMESTAMPTZ NOT NULL,
    result_configuration_revision BIGINT NOT NULL CHECK (result_configuration_revision >= 1),
    result_configuration_schema_ref TEXT NOT NULL CHECK (length(trim(result_configuration_schema_ref)) > 0),
    result_configuration_content_digest TEXT NOT NULL CHECK (length(trim(result_configuration_content_digest)) > 0),
    result_configuration_external_ref TEXT NOT NULL CHECK (length(trim(result_configuration_external_ref)) > 0),
    result_configuration_created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, command_id),
    FOREIGN KEY (tenant_id, suite_instance_id) REFERENCES bos_suite_instances (tenant_id, id) ON DELETE RESTRICT
);
CREATE INDEX ix_bos_suite_lifecycle_audit_history ON bos_suite_lifecycle_audit (tenant_id, suite_instance_id, occurred_at DESC, command_id);

-- Forced tenant isolation; set numou.tenant_id only from trusted request context inside each transaction.
DO $$
DECLARE table_name text;
BEGIN
    FOREACH table_name IN ARRAY ARRAY['bos_suite_instances','bos_suite_selected_applications','bos_suite_installation_references','bos_suite_activation_operations','bos_suite_activation_packages','bos_suite_activation_installation_references','bos_suite_lifecycle_audit'] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', table_name);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', table_name);
        EXECUTE format('CREATE POLICY %I ON %I USING (tenant_id = nullif(current_setting(''numou.tenant_id'', true), '''')::uuid) WITH CHECK (tenant_id = nullif(current_setting(''numou.tenant_id'', true), '''')::uuid)', 'tenant_isolation_' || table_name, table_name);
    END LOOP;
END;
$$;
