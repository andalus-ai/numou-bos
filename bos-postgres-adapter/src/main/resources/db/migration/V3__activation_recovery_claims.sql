-- Operational coordination is separate from activation business state.
-- The fencing token changes on every successful claim/reclaim and prevents stale owners
-- from renewing or releasing a lease acquired by a later operator.
CREATE TABLE bos_suite_activation_recovery_claims (
    tenant_id UUID NOT NULL,
    operation_id UUID NOT NULL,
    owner_id VARCHAR(200) NOT NULL CHECK (length(trim(owner_id)) > 0),
    fencing_token UUID NOT NULL,
    claimed_at TIMESTAMPTZ NOT NULL,
    lease_until TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, operation_id),
    FOREIGN KEY (tenant_id, operation_id)
        REFERENCES bos_suite_activation_operations (tenant_id, id) ON DELETE RESTRICT,
    CHECK (lease_until > claimed_at)
);
CREATE INDEX ix_bos_activation_recovery_claim_expiry
    ON bos_suite_activation_recovery_claims (tenant_id, lease_until, operation_id);

ALTER TABLE bos_suite_activation_recovery_claims ENABLE ROW LEVEL SECURITY;
ALTER TABLE bos_suite_activation_recovery_claims FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_bos_suite_activation_recovery_claims
    ON bos_suite_activation_recovery_claims
    USING (tenant_id = nullif(current_setting('numou.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('numou.tenant_id', true), '')::uuid);
