CREATE TABLE reservation (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_id BIGINT NOT NULL UNIQUE,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    expires_at DATETIME NULL,
    FOREIGN KEY (warehouse_id, location_id) REFERENCES warehouse_location (warehouse_id, id),
    FOREIGN KEY (sku_id) REFERENCES sku (id),
    CHECK (quantity > 0),
    CHECK ((status = 'RESERVED' AND expires_at IS NOT NULL)
        OR (status IN ('PENDING', 'INSUFFICIENT') AND expires_at IS NULL))
) ENGINE = InnoDB;
