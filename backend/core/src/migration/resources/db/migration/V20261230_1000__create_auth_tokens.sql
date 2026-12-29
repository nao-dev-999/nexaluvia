SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.auth_tokens (
    token_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    token_hash varchar(64) NOT NULL,
    purpose_code char(2) NOT NULL,
    member_id bigint,
    admin_id bigint,
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_auth_tokens PRIMARY KEY (token_id),
    CONSTRAINT uq_auth_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_auth_tokens_member_id FOREIGN KEY (member_id) REFERENCES ec.members(member_id),
    CONSTRAINT fk_auth_tokens_admin_id FOREIGN KEY (admin_id) REFERENCES ec.admins(admin_id),
    CONSTRAINT ck_auth_tokens_owner CHECK ((member_id IS NULL) <> (admin_id IS NULL))
);
CREATE INDEX ix_auth_tokens_member_id ON ec.auth_tokens(member_id);
CREATE INDEX ix_auth_tokens_admin_id ON ec.auth_tokens(admin_id);
COMMENT ON TABLE ec.auth_tokens IS '認証トークン';
COMMENT ON COLUMN ec.auth_tokens.token_id IS 'トークンID';
COMMENT ON COLUMN ec.auth_tokens.token_hash IS 'トークンのSHA-256ハッシュ';
COMMENT ON COLUMN ec.auth_tokens.purpose_code IS '用途';
COMMENT ON COLUMN ec.auth_tokens.member_id IS '会員ID';
COMMENT ON COLUMN ec.auth_tokens.admin_id IS '管理者ID';
COMMENT ON COLUMN ec.auth_tokens.expires_at IS '有効期限';
COMMENT ON COLUMN ec.auth_tokens.used_at IS '使用日時';
COMMENT ON COLUMN ec.auth_tokens.version IS '更新番号';
COMMENT ON COLUMN ec.auth_tokens.created_at IS '作成日時';
COMMENT ON COLUMN ec.auth_tokens.created_by IS '作成者';
COMMENT ON COLUMN ec.auth_tokens.updated_at IS '更新日時';
COMMENT ON COLUMN ec.auth_tokens.updated_by IS '更新者';
COMMENT ON COLUMN ec.auth_tokens.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.auth_tokens.deleted_by IS '削除者';
