-- Initial catalog schema; no business data is inserted.
SET LOCAL lock_timeout = '3s';

CREATE TABLE ec.products (
    product_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    product_code varchar(20) NOT NULL,
    name varchar(120) NOT NULL,
    description text,
    publish_code char(2) NOT NULL,
    max_qty int NOT NULL DEFAULT 10,
    is_returnable boolean NOT NULL DEFAULT true,
    published_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_products PRIMARY KEY (product_id)
);
CREATE UNIQUE INDEX uq_products_product_code ON ec.products (product_code) WHERE deleted_at IS NULL;
COMMENT ON TABLE ec.products IS '商品：販売する商品';
COMMENT ON COLUMN ec.products.product_id IS '商品ID';
COMMENT ON COLUMN ec.products.product_code IS '商品コード：基幹のコード';
COMMENT ON COLUMN ec.products.name IS '商品名';
COMMENT ON COLUMN ec.products.description IS '商品説明';
COMMENT ON COLUMN ec.products.publish_code IS '公開状態：C02：10 下書き、20 公開、30 非公開';
COMMENT ON COLUMN ec.products.max_qty IS '1注文の上限数：1回の注文で買える、同じ規格の数（BR-011）';
COMMENT ON COLUMN ec.products.is_returnable IS '返品できる：falseなら、返品を受け付けない。商品ページに表示する（BR-031、BR-038）';
COMMENT ON COLUMN ec.products.published_at IS '公開日時：初めて公開にした日時。一度入れたら変えない。新着順と、通常価格と並べられるかの判定（BR-054）に使う';
COMMENT ON COLUMN ec.products.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.products.created_at IS '作成日時';
COMMENT ON COLUMN ec.products.created_by IS '作成者';
COMMENT ON COLUMN ec.products.updated_at IS '更新日時';
COMMENT ON COLUMN ec.products.updated_by IS '更新者';
COMMENT ON COLUMN ec.products.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.products.deleted_by IS '削除者';

CREATE TABLE ec.categories (
    category_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    parent_id bigint,
    name varchar(60) NOT NULL,
    sort_no int NOT NULL,
    is_active boolean NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_categories PRIMARY KEY (category_id),
    CONSTRAINT fk_categories_parent_id FOREIGN KEY (parent_id) REFERENCES ec.categories(category_id) ON DELETE NO ACTION
);
COMMENT ON TABLE ec.categories IS 'カテゴリ：商品の分類';
COMMENT ON COLUMN ec.categories.category_id IS 'カテゴリID';
COMMENT ON COLUMN ec.categories.parent_id IS '親カテゴリID';
COMMENT ON COLUMN ec.categories.name IS 'カテゴリ名';
COMMENT ON COLUMN ec.categories.sort_no IS '表示順';
COMMENT ON COLUMN ec.categories.is_active IS '有効';
COMMENT ON COLUMN ec.categories.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.categories.created_at IS '作成日時';
COMMENT ON COLUMN ec.categories.created_by IS '作成者';
COMMENT ON COLUMN ec.categories.updated_at IS '更新日時';
COMMENT ON COLUMN ec.categories.updated_by IS '更新者';
COMMENT ON COLUMN ec.categories.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.categories.deleted_by IS '削除者';

CREATE TABLE ec.product_images (
    image_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    product_id bigint NOT NULL,
    s3_key varchar(255) NOT NULL,
    alt_text varchar(120),
    sort_no int NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_product_images PRIMARY KEY (image_id),
    CONSTRAINT fk_product_images_product_id FOREIGN KEY (product_id) REFERENCES ec.products(product_id) ON DELETE NO ACTION
);
CREATE INDEX ix_product_images_product_id ON ec.product_images (product_id);
COMMENT ON TABLE ec.product_images IS '商品画像：商品の画像';
COMMENT ON COLUMN ec.product_images.image_id IS '画像ID';
COMMENT ON COLUMN ec.product_images.product_id IS '商品ID';
COMMENT ON COLUMN ec.product_images.s3_key IS '画像の保存先';
COMMENT ON COLUMN ec.product_images.alt_text IS '代替テキスト';
COMMENT ON COLUMN ec.product_images.sort_no IS '表示順';
COMMENT ON COLUMN ec.product_images.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.product_images.created_at IS '作成日時';
COMMENT ON COLUMN ec.product_images.created_by IS '作成者';
COMMENT ON COLUMN ec.product_images.updated_at IS '更新日時';
COMMENT ON COLUMN ec.product_images.updated_by IS '更新者';
COMMENT ON COLUMN ec.product_images.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.product_images.deleted_by IS '削除者';

CREATE TABLE ec.skus (
    sku_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    sku_code varchar(20) NOT NULL,
    product_id bigint NOT NULL,
    color varchar(40),
    size varchar(40),
    is_active boolean NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_skus PRIMARY KEY (sku_id),
    CONSTRAINT fk_skus_product_id FOREIGN KEY (product_id) REFERENCES ec.products(product_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_skus_sku_code ON ec.skus (sku_code) WHERE deleted_at IS NULL;
CREATE INDEX ix_skus_product_id ON ec.skus (product_id);
COMMENT ON TABLE ec.skus IS '規格：色やサイズごとの販売単位';
COMMENT ON COLUMN ec.skus.sku_id IS '規格ID';
COMMENT ON COLUMN ec.skus.sku_code IS '規格コード：倉庫、基幹と共通のコード';
COMMENT ON COLUMN ec.skus.product_id IS '商品ID';
COMMENT ON COLUMN ec.skus.color IS '色';
COMMENT ON COLUMN ec.skus.size IS 'サイズ';
COMMENT ON COLUMN ec.skus.is_active IS '販売中';
COMMENT ON COLUMN ec.skus.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.skus.created_at IS '作成日時';
COMMENT ON COLUMN ec.skus.created_by IS '作成者';
COMMENT ON COLUMN ec.skus.updated_at IS '更新日時';
COMMENT ON COLUMN ec.skus.updated_by IS '更新者';
COMMENT ON COLUMN ec.skus.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.skus.deleted_by IS '削除者';

CREATE TABLE ec.product_categories (
    product_category_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    product_id bigint NOT NULL,
    category_id bigint NOT NULL,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_product_categories PRIMARY KEY (product_category_id),
    CONSTRAINT fk_product_categories_product_id FOREIGN KEY (product_id) REFERENCES ec.products(product_id) ON DELETE NO ACTION,
    CONSTRAINT fk_product_categories_category_id FOREIGN KEY (category_id) REFERENCES ec.categories(category_id) ON DELETE NO ACTION
);
CREATE UNIQUE INDEX uq_product_categories_product_id_category_id ON ec.product_categories (product_id, category_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_product_categories_category_id ON ec.product_categories (category_id);
COMMENT ON TABLE ec.product_categories IS '商品カテゴリ：商品とカテゴリの対応';
COMMENT ON COLUMN ec.product_categories.product_category_id IS '商品カテゴリID';
COMMENT ON COLUMN ec.product_categories.product_id IS '商品ID：カテゴリIDと合わせて重複不可';
COMMENT ON COLUMN ec.product_categories.category_id IS 'カテゴリID';
COMMENT ON COLUMN ec.product_categories.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.product_categories.created_at IS '作成日時';
COMMENT ON COLUMN ec.product_categories.created_by IS '作成者';
COMMENT ON COLUMN ec.product_categories.updated_at IS '更新日時';
COMMENT ON COLUMN ec.product_categories.updated_by IS '更新者';
COMMENT ON COLUMN ec.product_categories.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.product_categories.deleted_by IS '削除者';

CREATE TABLE ec.inventories (
    inventory_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    sku_id bigint NOT NULL,
    stock_qty int NOT NULL,
    allocated_qty int NOT NULL DEFAULT 0,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_inventories PRIMARY KEY (inventory_id),
    CONSTRAINT fk_inventories_sku_id FOREIGN KEY (sku_id) REFERENCES ec.skus(sku_id) ON DELETE NO ACTION,
    CONSTRAINT ck_inventories_allocated_qty CHECK (allocated_qty >= 0 AND allocated_qty <= stock_qty)
);
CREATE UNIQUE INDEX uq_inventories_sku_id ON ec.inventories (sku_id) WHERE deleted_at IS NULL;
COMMENT ON TABLE ec.inventories IS '在庫：規格ごとの在庫';
COMMENT ON COLUMN ec.inventories.inventory_id IS '在庫ID';
COMMENT ON COLUMN ec.inventories.sku_id IS '規格ID';
COMMENT ON COLUMN ec.inventories.stock_qty IS '在庫数：倉庫にある数';
COMMENT ON COLUMN ec.inventories.allocated_qty IS '引き当て数：0以上、在庫数以下';
COMMENT ON COLUMN ec.inventories.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.inventories.created_at IS '作成日時';
COMMENT ON COLUMN ec.inventories.created_by IS '作成者';
COMMENT ON COLUMN ec.inventories.updated_at IS '更新日時';
COMMENT ON COLUMN ec.inventories.updated_by IS '更新者';
COMMENT ON COLUMN ec.inventories.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.inventories.deleted_by IS '削除者';

CREATE TABLE ec.prices (
    price_id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    sku_id bigint NOT NULL,
    price_code char(2) NOT NULL,
    amount int NOT NULL,
    start_at timestamptz NOT NULL,
    end_at timestamptz,
    version int NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(40) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by varchar(40) NOT NULL,
    deleted_at timestamptz,
    deleted_by varchar(40),
    CONSTRAINT pk_prices PRIMARY KEY (price_id),
    CONSTRAINT fk_prices_sku_id FOREIGN KEY (sku_id) REFERENCES ec.skus(sku_id) ON DELETE NO ACTION
);
CREATE INDEX ix_prices_sku_id_start_at_end_at ON ec.prices (sku_id, start_at, end_at);
COMMENT ON TABLE ec.prices IS '価格：規格ごとの価格と期間';
COMMENT ON COLUMN ec.prices.price_id IS '価格ID';
COMMENT ON COLUMN ec.prices.sku_id IS '規格ID';
COMMENT ON COLUMN ec.prices.price_code IS '価格区分：C03：10 通常、20 セール';
COMMENT ON COLUMN ec.prices.amount IS '価格：税込、円';
COMMENT ON COLUMN ec.prices.start_at IS '開始日時';
COMMENT ON COLUMN ec.prices.end_at IS '終了日時：通常価格は空';
COMMENT ON COLUMN ec.prices.version IS '更新番号：更新のたびに1を足す';
COMMENT ON COLUMN ec.prices.created_at IS '作成日時';
COMMENT ON COLUMN ec.prices.created_by IS '作成者';
COMMENT ON COLUMN ec.prices.updated_at IS '更新日時';
COMMENT ON COLUMN ec.prices.updated_by IS '更新者';
COMMENT ON COLUMN ec.prices.deleted_at IS '削除日時';
COMMENT ON COLUMN ec.prices.deleted_by IS '削除者';

