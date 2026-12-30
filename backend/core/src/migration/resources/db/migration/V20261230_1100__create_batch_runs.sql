SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.batch_runs (
    run_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    batch_id varchar(10) NOT NULL,
    started_at timestamptz NOT NULL,
    ended_at timestamptz,
    status_code char(2) NOT NULL,
    processed_count int NOT NULL DEFAULT 0,
    error_count int NOT NULL DEFAULT 0,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_batch_runs PRIMARY KEY (run_id),
    CONSTRAINT ck_batch_runs_status CHECK (status_code IN ('10', '20', '30', '90')),
    CONSTRAINT ck_batch_runs_counts CHECK (processed_count >= 0 AND error_count >= 0)
);
CREATE INDEX ix_batch_runs_batch_id_status_code ON ec.batch_runs (batch_id, status_code);
CREATE INDEX ix_operation_logs_operated_at ON ec.operation_logs (operated_at, operation_log_id);
COMMENT ON TABLE ec.batch_runs IS 'バッチ実行履歴';
