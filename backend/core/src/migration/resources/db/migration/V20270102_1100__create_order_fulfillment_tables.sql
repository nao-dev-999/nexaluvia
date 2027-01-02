-- AP0016: shipment and return history.
SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.shipments (
    shipment_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    order_id bigint NOT NULL,
    carrier_code char(2) NOT NULL,
    tracking_no varchar(20) NOT NULL,
    shipped_at timestamptz NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_shipments PRIMARY KEY (shipment_id),
    CONSTRAINT fk_shipments_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE NO ACTION
);
CREATE INDEX ix_shipments_order_id ON ec.shipments (order_id);
COMMENT ON TABLE ec.shipments IS '出荷の記録';

CREATE TABLE ec.returns (
    return_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    order_id bigint NOT NULL,
    status_code char(2) NOT NULL,
    reason_code char(2) NOT NULL,
    comment varchar(500),
    requested_at timestamptz NOT NULL,
    inspected_at timestamptz,
    refund_amount int,
    approved_by varchar(40),
    approved_at timestamptz,
    refunded_at timestamptz,
    return_tracking_no varchar(20),
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_returns PRIMARY KEY (return_id),
    CONSTRAINT fk_returns_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE NO ACTION
);
CREATE INDEX ix_returns_order_id ON ec.returns (order_id);
COMMENT ON TABLE ec.returns IS '返品の記録';
COMMENT ON COLUMN ec.returns.status_code IS 'C10：10 受付、20 返金承認待、30 不合格、40 返金済、50 取り下げ';

CREATE TABLE ec.return_items (
    return_item_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    return_id bigint NOT NULL,
    order_item_id bigint NOT NULL,
    quantity int NOT NULL,
    arrived_on date,
    inspection_code char(2),
    reject_reason varchar(200),
    restockable boolean,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_return_items PRIMARY KEY (return_item_id),
    CONSTRAINT fk_return_items_return_id FOREIGN KEY (return_id) REFERENCES ec.returns(return_id) ON DELETE NO ACTION,
    CONSTRAINT fk_return_items_order_item_id FOREIGN KEY (order_item_id) REFERENCES ec.order_items(order_item_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_return_items_return_id_order_item_id
    ON ec.return_items (return_id, order_item_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_return_items_order_item_id ON ec.return_items (order_item_id);
COMMENT ON TABLE ec.return_items IS '返品する商品';
