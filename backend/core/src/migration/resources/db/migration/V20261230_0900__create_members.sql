-- Member account table for authentication and lock management. No business data is inserted.
SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.members (
    member_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    email varchar(254) NOT NULL,
    password_hash varchar(255),
    login_fail_count int NOT NULL DEFAULT 0,
    locked_until timestamptz,
    full_name varchar(80) NOT NULL,
    phone varchar(15),
    terms_version varchar(20),
    terms_agreed_at timestamptz,
    status_code char(2) NOT NULL,
    point_balance int NOT NULL DEFAULT 0,
    withdrawn_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_members PRIMARY KEY (member_id)
);
CREATE UNIQUE INDEX uq_members_email ON ec.members (email)
    WHERE status_code <> '90' AND deleted_at IS NULL;
COMMENT ON TABLE ec.members IS '会員：登録したお客様';
COMMENT ON COLUMN ec.members.member_id IS '会員ID';
COMMENT ON COLUMN ec.members.email IS 'メールアドレス';
COMMENT ON COLUMN ec.members.password_hash IS 'パスワードハッシュ';
COMMENT ON COLUMN ec.members.login_fail_count IS '連続失敗回数';
COMMENT ON COLUMN ec.members.locked_until IS 'ロック解除日時';
COMMENT ON COLUMN ec.members.full_name IS '氏名';
COMMENT ON COLUMN ec.members.phone IS '電話番号';
COMMENT ON COLUMN ec.members.terms_version IS '規約の版';
COMMENT ON COLUMN ec.members.terms_agreed_at IS '規約の同意日時';
COMMENT ON COLUMN ec.members.status_code IS '会員状態';
COMMENT ON COLUMN ec.members.point_balance IS 'ポイント残高';
COMMENT ON COLUMN ec.members.withdrawn_at IS '退会日時';
COMMENT ON COLUMN ec.members.version IS '更新番号';
COMMENT ON COLUMN ec.members.created_at IS '作成日時';
COMMENT ON COLUMN ec.members.created_by IS '作成者';
COMMENT ON COLUMN ec.members.updated_at IS '更新日時';
COMMENT ON COLUMN ec.members.updated_by IS '更新者';
COMMENT ON COLUMN ec.members.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.members.deleted_by IS '削除者';
