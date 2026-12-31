-- Cart and coupon prerequisites. Orders are created here solely for the coupon-use foreign key.
SET LOCAL lock_timeout = '3s';
CREATE SEQUENCE ec.order_no_seq AS bigint;

CREATE TABLE ec.coupons (
    coupon_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    coupon_code varchar(20) NOT NULL,
    name varchar(60) NOT NULL,
    discount_code char(2) NOT NULL,
    discount_value int NOT NULL,
    min_amount int NOT NULL,
    usage_limit int,
    used_count int NOT NULL DEFAULT 0,
    start_at timestamptz NOT NULL,
    end_at timestamptz NOT NULL,
    is_active boolean NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_coupons PRIMARY KEY (coupon_id)
);
CREATE UNIQUE INDEX uq_coupons_coupon_code ON ec.coupons (coupon_code) WHERE deleted_at IS NULL;
COMMENT ON TABLE ec.coupons IS '割引の条件';
COMMENT ON COLUMN ec.coupons.coupon_id IS 'クーポンID';
COMMENT ON COLUMN ec.coupons.coupon_code IS 'クーポンコード：お客様が入力するコード';
COMMENT ON COLUMN ec.coupons.name IS 'クーポン名';
COMMENT ON COLUMN ec.coupons.discount_code IS '割引区分：C12：10 定額（円）、20 定率（%）';
COMMENT ON COLUMN ec.coupons.discount_value IS '割引値：円または%';
COMMENT ON COLUMN ec.coupons.min_amount IS '最低購入額';
COMMENT ON COLUMN ec.coupons.usage_limit IS '利用上限数：空は無制限';
COMMENT ON COLUMN ec.coupons.used_count IS '利用済み数';
COMMENT ON COLUMN ec.coupons.start_at IS '開始日時';
COMMENT ON COLUMN ec.coupons.end_at IS '終了日時';
COMMENT ON COLUMN ec.coupons.is_active IS '有効';
COMMENT ON COLUMN ec.coupons.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.coupons.created_at IS '作成日時';
COMMENT ON COLUMN ec.coupons.created_by IS '作成者';
COMMENT ON COLUMN ec.coupons.updated_at IS '更新日時';
COMMENT ON COLUMN ec.coupons.updated_by IS '更新者';
COMMENT ON COLUMN ec.coupons.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.coupons.deleted_by IS '削除者';

CREATE TABLE ec.carts (
    cart_id uuid NOT NULL,
    member_id bigint,
    coupon_id bigint,
    last_updated_at timestamptz NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_carts PRIMARY KEY (cart_id),
    CONSTRAINT fk_carts_member_id FOREIGN KEY (member_id) REFERENCES ec.members(member_id) ON DELETE NO ACTION,
    CONSTRAINT fk_carts_coupon_id FOREIGN KEY (coupon_id) REFERENCES ec.coupons(coupon_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_carts_member_id ON ec.carts (member_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_carts_coupon_id ON ec.carts (coupon_id);
COMMENT ON TABLE ec.carts IS '購入前の商品';
COMMENT ON COLUMN ec.carts.cart_id IS 'カートID';
COMMENT ON COLUMN ec.carts.member_id IS '会員ID：非会員は空';
COMMENT ON COLUMN ec.carts.coupon_id IS 'クーポンID';
COMMENT ON COLUMN ec.carts.last_updated_at IS '最終更新日時';
COMMENT ON COLUMN ec.carts.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.carts.created_at IS '作成日時';
COMMENT ON COLUMN ec.carts.created_by IS '作成者';
COMMENT ON COLUMN ec.carts.updated_at IS '更新日時';
COMMENT ON COLUMN ec.carts.updated_by IS '更新者';
COMMENT ON COLUMN ec.carts.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.carts.deleted_by IS '削除者';

CREATE TABLE ec.cart_items (
    cart_item_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    cart_id uuid NOT NULL,
    sku_id bigint NOT NULL,
    quantity int NOT NULL,
    price_when_added int NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_cart_items PRIMARY KEY (cart_item_id),
    CONSTRAINT fk_cart_items_cart_id FOREIGN KEY (cart_id) REFERENCES ec.carts(cart_id) ON DELETE NO ACTION,
    CONSTRAINT fk_cart_items_sku_id FOREIGN KEY (sku_id) REFERENCES ec.skus(sku_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_cart_items_cart_id_sku_id ON ec.cart_items (cart_id, sku_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_cart_items_sku_id ON ec.cart_items (sku_id);
COMMENT ON TABLE ec.cart_items IS 'カートの中の商品';
COMMENT ON COLUMN ec.cart_items.cart_item_id IS 'カート明細ID';
COMMENT ON COLUMN ec.cart_items.cart_id IS 'カートID';
COMMENT ON COLUMN ec.cart_items.sku_id IS '規格ID：カートIDと合わせて重複不可';
COMMENT ON COLUMN ec.cart_items.quantity IS '数量';
COMMENT ON COLUMN ec.cart_items.price_when_added IS '入れた時の価格：税込、円。カートに入れた時の価格。注文確認画面で、価格が変わったことを知らせるために使う（BR-003）';
COMMENT ON COLUMN ec.cart_items.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.cart_items.created_at IS '作成日時';
COMMENT ON COLUMN ec.cart_items.created_by IS '作成者';
COMMENT ON COLUMN ec.cart_items.updated_at IS '更新日時';
COMMENT ON COLUMN ec.cart_items.updated_by IS '更新者';
COMMENT ON COLUMN ec.cart_items.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.cart_items.deleted_by IS '削除者';

CREATE TABLE ec.orders (
    order_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    order_no varchar(16) NOT NULL,
    member_id bigint,
    contact_email varchar(254) NOT NULL,
    status_code char(2) NOT NULL,
    recipient_name varchar(80) NOT NULL,
    postal_code char(7) NOT NULL,
    ship_address varchar(310) NOT NULL,
    ship_phone varchar(11) NOT NULL,
    shipping_method_code char(2) NOT NULL,
    delivery_date date,
    delivery_slot_code char(2),
    item_total int NOT NULL,
    coupon_discount int NOT NULL,
    shipping_fee int NOT NULL,
    point_used int NOT NULL,
    pay_total int NOT NULL,
    tax_total int NOT NULL,
    idempotency_key varchar(64) NOT NULL,
    ordered_at timestamptz NOT NULL,
    terms_version varchar(20),
    terms_agreed_at timestamptz,
    confirm_due_at timestamptz,
    warehouse_sent_at timestamptz,
    points_granted_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_orders PRIMARY KEY (order_id),
    CONSTRAINT fk_orders_member_id FOREIGN KEY (member_id) REFERENCES ec.members(member_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_orders_order_no ON ec.orders (order_no);
CREATE UNIQUE INDEX uq_orders_idempotency_key ON ec.orders (idempotency_key);
CREATE INDEX ix_orders_status_code_ordered_at ON ec.orders (status_code, ordered_at);
CREATE INDEX ix_orders_member_id_ordered_at ON ec.orders (member_id, ordered_at);
COMMENT ON TABLE ec.orders IS '1回の注文';
COMMENT ON COLUMN ec.orders.order_id IS '注文ID';
COMMENT ON COLUMN ec.orders.order_no IS '注文番号：お客様に見せる番号。連番は、シーケンス（order_no_seq）から取る';
COMMENT ON COLUMN ec.orders.member_id IS '会員ID：非会員は空。退会から10年たった会員は、BT0020が空にする（決定事項No.142）';
COMMENT ON COLUMN ec.orders.contact_email IS '連絡先メール';
COMMENT ON COLUMN ec.orders.status_code IS '注文状態：C04：10 決済待ち、15 確認待ち、20 出荷待ち、30 出荷指示済み、40 出荷済み、60 返品済み、90 キャンセル。返品の途中の状態は、返品（returns）で持つ';
COMMENT ON COLUMN ec.orders.recipient_name IS '宛名：注文時点の値を保存';
COMMENT ON COLUMN ec.orders.postal_code IS '郵便番号';
COMMENT ON COLUMN ec.orders.ship_address IS '配送先住所';
COMMENT ON COLUMN ec.orders.ship_phone IS '配送先電話番号';
COMMENT ON COLUMN ec.orders.shipping_method_code IS '配送方法：C05：10 宅配便';
COMMENT ON COLUMN ec.orders.delivery_date IS '希望日';
COMMENT ON COLUMN ec.orders.delivery_slot_code IS '希望時間帯：C06：00 指定なし、10 午前中、20 14〜16時、30 16〜18時、40 18〜20時、50 19〜21時';
COMMENT ON COLUMN ec.orders.item_total IS '商品合計';
COMMENT ON COLUMN ec.orders.coupon_discount IS 'クーポン割引';
COMMENT ON COLUMN ec.orders.shipping_fee IS '送料';
COMMENT ON COLUMN ec.orders.point_used IS '利用ポイント';
COMMENT ON COLUMN ec.orders.pay_total IS '支払い合計';
COMMENT ON COLUMN ec.orders.tax_total IS '内消費税';
COMMENT ON COLUMN ec.orders.idempotency_key IS '二重送信防止キー';
COMMENT ON COLUMN ec.orders.ordered_at IS '注文日時';
COMMENT ON COLUMN ec.orders.terms_version IS '規約の版：非会員が、注文の時に同意した規約の版（BR-055）。会員の注文は空';
COMMENT ON COLUMN ec.orders.terms_agreed_at IS '規約の同意日時：同上';
COMMENT ON COLUMN ec.orders.confirm_due_at IS '確認期限：確認待ちにした時に、翌営業日の正午を入れる（BR-027）';
COMMENT ON COLUMN ec.orders.warehouse_sent_at IS '倉庫送信日時：BT0006（注文送信）が、倉庫へ送った後に入れる';
COMMENT ON COLUMN ec.orders.points_granted_at IS 'ポイント付与日時：BT0011（ポイント付与）が、付与した後に入れる';
COMMENT ON COLUMN ec.orders.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.orders.created_at IS '作成日時';
COMMENT ON COLUMN ec.orders.created_by IS '作成者';
COMMENT ON COLUMN ec.orders.updated_at IS '更新日時';
COMMENT ON COLUMN ec.orders.updated_by IS '更新者';
COMMENT ON COLUMN ec.orders.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.orders.deleted_by IS '削除者';

CREATE TABLE ec.coupon_uses (
    coupon_use_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    coupon_id bigint NOT NULL,
    order_id bigint NOT NULL,
    member_id bigint,
    discount_amount int NOT NULL,
    canceled_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_coupon_uses PRIMARY KEY (coupon_use_id),
    CONSTRAINT fk_coupon_uses_coupon_id FOREIGN KEY (coupon_id) REFERENCES ec.coupons(coupon_id) ON DELETE NO ACTION,
    CONSTRAINT fk_coupon_uses_order_id FOREIGN KEY (order_id) REFERENCES ec.orders(order_id) ON DELETE NO ACTION,
    CONSTRAINT fk_coupon_uses_member_id FOREIGN KEY (member_id) REFERENCES ec.members(member_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_coupon_uses_order_id ON ec.coupon_uses (order_id) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX uq_coupon_uses_coupon_id_member_id ON ec.coupon_uses (coupon_id, member_id) WHERE deleted_at IS NULL AND canceled_at IS NULL;
CREATE INDEX ix_coupon_uses_coupon_id ON ec.coupon_uses (coupon_id);
CREATE INDEX ix_coupon_uses_member_id ON ec.coupon_uses (member_id);
COMMENT ON TABLE ec.coupon_uses IS '使った記録';
COMMENT ON COLUMN ec.coupon_uses.coupon_use_id IS '利用ID';
COMMENT ON COLUMN ec.coupon_uses.coupon_id IS 'クーポンID';
COMMENT ON COLUMN ec.coupon_uses.order_id IS '注文ID';
COMMENT ON COLUMN ec.coupon_uses.member_id IS '会員ID：登録する時は必ず入れる。退会から10年たった会員は、BT0020が空にする（決定事項No.142）';
COMMENT ON COLUMN ec.coupon_uses.discount_amount IS '割引額';
COMMENT ON COLUMN ec.coupon_uses.canceled_at IS '取消日時';
COMMENT ON COLUMN ec.coupon_uses.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.coupon_uses.created_at IS '作成日時';
COMMENT ON COLUMN ec.coupon_uses.created_by IS '作成者';
COMMENT ON COLUMN ec.coupon_uses.updated_at IS '更新日時';
COMMENT ON COLUMN ec.coupon_uses.updated_by IS '更新者';
COMMENT ON COLUMN ec.coupon_uses.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.coupon_uses.deleted_by IS '削除者';

CREATE TABLE ec.coupon_excluded_products (
    coupon_excluded_product_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    coupon_id bigint NOT NULL,
    product_id bigint NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_coupon_excluded_products PRIMARY KEY (coupon_excluded_product_id),
    CONSTRAINT fk_coupon_excluded_products_coupon_id FOREIGN KEY (coupon_id) REFERENCES ec.coupons(coupon_id) ON DELETE NO ACTION,
    CONSTRAINT fk_coupon_excluded_products_product_id FOREIGN KEY (product_id) REFERENCES ec.products(product_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_coupon_excluded_products_coupon_id_product_id ON ec.coupon_excluded_products (coupon_id, product_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_coupon_excluded_products_product_id ON ec.coupon_excluded_products (product_id);
COMMENT ON TABLE ec.coupon_excluded_products IS 'クーポンごとの、使えない商品（BR-020）';
COMMENT ON COLUMN ec.coupon_excluded_products.coupon_excluded_product_id IS 'クーポン対象外商品ID';
COMMENT ON COLUMN ec.coupon_excluded_products.coupon_id IS 'クーポンID：商品IDと合わせて重複不可';
COMMENT ON COLUMN ec.coupon_excluded_products.product_id IS '商品ID';
COMMENT ON COLUMN ec.coupon_excluded_products.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.coupon_excluded_products.created_at IS '作成日時';
COMMENT ON COLUMN ec.coupon_excluded_products.created_by IS '作成者';
COMMENT ON COLUMN ec.coupon_excluded_products.updated_at IS '更新日時';
COMMENT ON COLUMN ec.coupon_excluded_products.updated_by IS '更新者';
COMMENT ON COLUMN ec.coupon_excluded_products.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.coupon_excluded_products.deleted_by IS '削除者';
