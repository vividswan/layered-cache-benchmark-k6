CREATE TABLE IF NOT EXISTS product (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    name       VARCHAR(255)  NOT NULL,
    price      BIGINT        NOT NULL,
    brand_id   BIGINT        NOT NULL,
    brand_name VARCHAR(255)  NOT NULL,
    like_count BIGINT        NOT NULL DEFAULT 0,
    INDEX idx_product_brand_like (brand_id, like_count DESC)
);
