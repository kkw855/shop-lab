-- Step 1: Modular Monolith 초기 스키마
-- 의도적으로 모듈 간 Foreign Key를 두지 않음 (Step 6 Database per Service 분리 시 결합 제거)

-- Catalog Bounded Context
CREATE TABLE products (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    price      BIGINT       NOT NULL CHECK (price >= 0),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Inventory Bounded Context
CREATE TABLE inventories (
    product_id BIGINT PRIMARY KEY,
    stock      INT    NOT NULL CHECK (stock >= 0)
);

-- Order Bounded Context
CREATE TABLE orders (
    id         BIGSERIAL PRIMARY KEY,
    product_id BIGINT      NOT NULL,
    quantity   INT         NOT NULL CHECK (quantity > 0),
    unit_price BIGINT      NOT NULL CHECK (unit_price >= 0),
    status     VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_orders_product_id ON orders (product_id);

-- Notification Bounded Context
CREATE TABLE notifications (
    id       BIGSERIAL PRIMARY KEY,
    order_id BIGINT      NOT NULL,
    message  TEXT        NOT NULL,
    sent_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_notifications_order_id ON notifications (order_id);
