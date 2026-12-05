CREATE TABLE outbound_order (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    warehouse_id BIGINT NOT NULL,
    request_key VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reservation_id BIGINT NULL,
    UNIQUE KEY uk_order_request (warehouse_id, request_key),
    KEY ix_order_recovery (status, id),
    CHECK (status IN ('PENDING','RESERVED','INSUFFICIENT','INVALID'))
) ENGINE = InnoDB;

CREATE TABLE outbound_order_line (
    order_id BIGINT NOT NULL,
    line_no INT NOT NULL CHECK (line_no = 1),
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (order_id, line_no),
    FOREIGN KEY (order_id) REFERENCES outbound_order (id)
) ENGINE = InnoDB;
