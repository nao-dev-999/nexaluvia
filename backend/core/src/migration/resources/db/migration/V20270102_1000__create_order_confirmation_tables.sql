-- AP0015: order details, payment, order status history and point ledger.
SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.order_items (
    order_item_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    order_id bigint NOT NULL,
    sku_id bigint NOT NULL,
    product_name varchar(120) NOT NULL,
    unit_price int NOT NULL,
    tax_rate smallint NOT NULL,
    quantity int NOT NULL,
    coupon_allocated int NOT NULL DEFAULT 0,
    point_allocated int NOT NULL DEFAULT 0,
    is_returnable boolean NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_order_items PRIMARY KEY (order_item_id),
    CONSTRAINT fk_order_items_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE NO ACTION,
    CONSTRAINT fk_order_items_sku_id FOREIGN KEY (sku_id) REFERENCES ec.skus(sku_id) ON DELETE NO ACTION
);
CREATE INDEX ix_order_items_order_id ON ec.order_items (order_id);
CREATE INDEX ix_order_items_sku_id ON ec.order_items (sku_id);
COMMENT ON TABLE ec.order_items IS '注文に含まれる商品';
COMMENT ON COLUMN ec.order_items.product_name IS '注文時点の商品名';
COMMENT ON COLUMN ec.order_items.unit_price IS '税込単価';
COMMENT ON COLUMN ec.order_items.tax_rate IS '注文時点の税率';
COMMENT ON COLUMN ec.order_items.coupon_allocated IS 'クーポン割引の明細別割り当て額';
COMMENT ON COLUMN ec.order_items.point_allocated IS 'ポイントの明細別割り当て額';
COMMENT ON COLUMN ec.order_items.is_returnable IS '注文時点の返品可否';

CREATE TABLE ec.order_status_logs (
    status_log_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    order_id bigint NOT NULL,
    from_code char(2),
    to_code char(2) NOT NULL,
    reason varchar(200),
    changed_by varchar(40) NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_order_status_logs PRIMARY KEY (status_log_id),
    CONSTRAINT fk_order_status_logs_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE NO ACTION
);
CREATE INDEX ix_order_status_logs_order_id ON ec.order_status_logs (order_id);
COMMENT ON TABLE ec.order_status_logs IS '注文状態が変わった記録';
COMMENT ON COLUMN ec.order_status_logs.from_code IS '変更前の注文状態';
COMMENT ON COLUMN ec.order_status_logs.to_code IS '変更後の注文状態';
COMMENT ON COLUMN ec.order_status_logs.changed_by IS '変更者';

CREATE TABLE ec.payments (
    payment_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    order_id bigint NOT NULL,
    method_code char(2) NOT NULL,
    transaction_id varchar(64),
    amount int NOT NULL,
    status_code char(2) NOT NULL,
    authorized_at timestamptz,
    auth_expires_at timestamptz,
    captured_at timestamptz,
    refunded_amount int NOT NULL DEFAULT 0,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_payments PRIMARY KEY (payment_id),
    CONSTRAINT fk_payments_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_payments_transaction_id ON ec.payments (transaction_id);
CREATE INDEX ix_payments_order_id ON ec.payments (order_id);
COMMENT ON TABLE ec.payments IS '与信と売上の記録';
COMMENT ON COLUMN ec.payments.method_code IS 'C07：10 クレジットカード、20 ポイント全額';
COMMENT ON COLUMN ec.payments.status_code IS 'C08：10 与信依頼中、15 本人認証待ち、20 与信済み、30 与信失敗、40 売上確定済み、50 取消済み、60 一部返金、70 全額返金';
COMMENT ON COLUMN ec.payments.captured_at IS '請求額0円の注文は出荷済みになった時に登録';

CREATE TABLE ec.point_entries (
    point_entry_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    member_id bigint NOT NULL,
    order_id bigint,
    entry_code char(2) NOT NULL,
    points int NOT NULL,
    remaining int NOT NULL,
    expires_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_point_entries PRIMARY KEY (point_entry_id),
    CONSTRAINT fk_point_entries_member_id FOREIGN KEY (member_id) REFERENCES ec.members(member_id) ON DELETE NO ACTION,
    CONSTRAINT fk_point_entries_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE SET NULL
);
CREATE INDEX ix_point_entries_member_id_expires_at ON ec.point_entries (member_id, expires_at);
CREATE INDEX ix_point_entries_order_id ON ec.point_entries (order_id);
COMMENT ON TABLE ec.point_entries IS '付与、利用、失効、戻し';
COMMENT ON COLUMN ec.point_entries.entry_code IS 'C13：10 付与、20 利用、30 失効、40 取り消し、返品による戻し';
COMMENT ON COLUMN ec.point_entries.points IS '付与と戻しはプラス、利用と失効はマイナス';
COMMENT ON COLUMN ec.point_entries.remaining IS '付与と戻しで使う未使用数、利用と失効は0';
COMMENT ON COLUMN ec.point_entries.expires_at IS '利用行は元の付与分の有効期限、戻しは最低30日';

-- The original cart ID survives cart deletion; only pending orders block new checkout.
ALTER TABLE ec.orders ADD COLUMN source_cart_id uuid;
CREATE UNIQUE INDEX uq_orders_pending_cart ON ec.orders(source_cart_id)
    WHERE status_code = '10' AND deleted_at IS NULL;
COMMENT ON COLUMN ec.orders.source_cart_id IS '元カートID。決済待ちの二重注文防止に利用';
