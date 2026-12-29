-- Supports bounded tenant-scoped recovery discovery without scanning terminal operations.
CREATE INDEX ix_bos_activation_recovery_queue
    ON bos_suite_activation_operations (tenant_id, updated_at ASC, created_at ASC, id ASC)
    WHERE operation_status IN ('REQUESTED', 'INSTALLING', 'WAITING_FOR_ENABLEMENT');
