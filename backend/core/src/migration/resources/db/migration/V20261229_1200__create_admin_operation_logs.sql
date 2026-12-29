-- Audit log and its designed administrator FK. No accounts or credentials are seeded.
SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.admins (
    admin_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    email varchar(254) NOT NULL,
    password_hash varchar(255) NOT NULL,
    login_fail_count int NOT NULL DEFAULT 0,
    locked_until timestamptz,
    mfa_secret varchar(255),
    name varchar(80) NOT NULL,
    role_code char(2) NOT NULL,
    is_active boolean NOT NULL,
    disabled_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_admins PRIMARY KEY (admin_id)
);
CREATE UNIQUE INDEX uq_admins_email ON ec.admins (email) WHERE deleted_at IS NULL;
COMMENT ON TABLE ec.admins IS '管理者：管理画面の利用者';
COMMENT ON COLUMN ec.admins.admin_id IS '管理者ID';
COMMENT ON COLUMN ec.admins.email IS 'メールアドレス';
COMMENT ON COLUMN ec.admins.password_hash IS 'パスワードハッシュ';
COMMENT ON COLUMN ec.admins.login_fail_count IS '連続失敗回数';
COMMENT ON COLUMN ec.admins.locked_until IS 'ロック解除日時';
COMMENT ON COLUMN ec.admins.mfa_secret IS '多要素認証の秘密鍵（暗号化）';
COMMENT ON COLUMN ec.admins.name IS '管理者名';
COMMENT ON COLUMN ec.admins.role_code IS '役割';
COMMENT ON COLUMN ec.admins.is_active IS '有効';
COMMENT ON COLUMN ec.admins.disabled_at IS '停止日時';
COMMENT ON COLUMN ec.admins.version IS '更新番号';
COMMENT ON COLUMN ec.admins.created_at IS '作成日時';
COMMENT ON COLUMN ec.admins.created_by IS '作成者';
COMMENT ON COLUMN ec.admins.updated_at IS '更新日時';
COMMENT ON COLUMN ec.admins.updated_by IS '更新者';
COMMENT ON COLUMN ec.admins.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.admins.deleted_by IS '削除者';

CREATE TABLE ec.operation_logs (
    operation_log_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    admin_id bigint NOT NULL,
    operation varchar(60) NOT NULL,
    target varchar(120) NOT NULL,
    ip_address varchar(45) NOT NULL,
    operated_at timestamptz NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_operation_logs PRIMARY KEY (operation_log_id),
    CONSTRAINT fk_operation_logs_admin_id FOREIGN KEY (admin_id) REFERENCES ec.admins(admin_id) ON DELETE NO ACTION
);
CREATE INDEX ix_operation_logs_admin_id ON ec.operation_logs (admin_id);
COMMENT ON TABLE ec.operation_logs IS '操作ログ：管理者の操作';
COMMENT ON COLUMN ec.operation_logs.operation_log_id IS '操作ログID';
COMMENT ON COLUMN ec.operation_logs.admin_id IS '管理者ID';
COMMENT ON COLUMN ec.operation_logs.operation IS '操作';
COMMENT ON COLUMN ec.operation_logs.target IS '対象';
COMMENT ON COLUMN ec.operation_logs.ip_address IS '接続元';
COMMENT ON COLUMN ec.operation_logs.operated_at IS '操作日時';
COMMENT ON COLUMN ec.operation_logs.version IS '更新番号';
COMMENT ON COLUMN ec.operation_logs.created_at IS '作成日時';
COMMENT ON COLUMN ec.operation_logs.created_by IS '作成者';
COMMENT ON COLUMN ec.operation_logs.updated_at IS '更新日時';
COMMENT ON COLUMN ec.operation_logs.updated_by IS '更新者';
COMMENT ON COLUMN ec.operation_logs.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.operation_logs.deleted_by IS '削除者';
