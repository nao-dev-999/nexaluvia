-- Outbox for transactional mail registration. Delivery is performed separately.
SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.mail_queue (
    mail_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    template_code varchar(10) NOT NULL,
    to_address varchar(254) NOT NULL,
    params jsonb NOT NULL,
    status_code char(2) NOT NULL,
    retry_count int NOT NULL DEFAULT 0,
    sent_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_mail_queue PRIMARY KEY (mail_id)
);
CREATE INDEX ix_mail_queue_status_code_created_at ON ec.mail_queue (status_code, created_at);
COMMENT ON TABLE ec.mail_queue IS '送信メール：送信待ちと送信結果';
COMMENT ON COLUMN ec.mail_queue.mail_id IS 'メールID';
COMMENT ON COLUMN ec.mail_queue.template_code IS 'メール種別';
COMMENT ON COLUMN ec.mail_queue.to_address IS '宛先';
COMMENT ON COLUMN ec.mail_queue.params IS '差し込み値';
COMMENT ON COLUMN ec.mail_queue.status_code IS '送信状態';
COMMENT ON COLUMN ec.mail_queue.retry_count IS '再送回数';
COMMENT ON COLUMN ec.mail_queue.sent_at IS '送信日時';
COMMENT ON COLUMN ec.mail_queue.version IS '更新番号';
COMMENT ON COLUMN ec.mail_queue.created_at IS '作成日時';
COMMENT ON COLUMN ec.mail_queue.created_by IS '作成者';
COMMENT ON COLUMN ec.mail_queue.updated_at IS '更新日時';
COMMENT ON COLUMN ec.mail_queue.updated_by IS '更新者';
COMMENT ON COLUMN ec.mail_queue.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.mail_queue.deleted_by IS '削除者';
