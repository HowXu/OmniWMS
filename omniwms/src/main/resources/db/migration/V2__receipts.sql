CREATE TABLE receipt (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    warehouse_id BIGINT NOT NULL,
    receipt_no VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    posted_at TIMESTAMP NULL,
    UNIQUE KEY uk_receipt_no (warehouse_id, receipt_no),
    UNIQUE KEY uk_receipt_owner (warehouse_id, id),
    FOREIGN KEY (warehouse_id) REFERENCES warehouse (id),
    CHECK (
        (status = 'DRAFT' AND posted_at IS NULL)
        OR (status = 'POSTED' AND posted_at IS NOT NULL)
    )
) ENGINE = InnoDB;

CREATE TABLE receipt_line (
    receipt_id BIGINT NOT NULL,
    line_no INT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    PRIMARY KEY (receipt_id, line_no),
    FOREIGN KEY (warehouse_id, receipt_id) REFERENCES receipt (
        warehouse_id, id
    ),
    FOREIGN KEY (warehouse_id, location_id) REFERENCES warehouse_location (
        warehouse_id, id
    ),
    FOREIGN KEY (sku_id) REFERENCES sku (id),
    CHECK (line_no > 0 AND quantity > 0)
) ENGINE = InnoDB;

CREATE TABLE stock_movement (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    source_id BIGINT NOT NULL,
    source_line INT NOT NULL,
    delta_on_hand INT NOT NULL,
    delta_reserved INT NOT NULL,
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_movement_source (source_type, source_id, source_line),
    FOREIGN KEY (warehouse_id, location_id, sku_id)
    REFERENCES stock_balance (warehouse_id, location_id, sku_id)
) ENGINE = InnoDB;
