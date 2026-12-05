CREATE TABLE stock_count (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    reason VARCHAR(128) NOT NULL,
    operator_name VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    posted_at TIMESTAMP NULL,
    CHECK (
        (status = 'DRAFT' AND posted_at IS NULL)
        OR (status = 'POSTED' AND posted_at IS NOT NULL)
    )
) ENGINE = InnoDB;

CREATE TABLE stock_count_line (
    count_id BIGINT NOT NULL,
    line_no INT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    book_qty INT NOT NULL,
    counted_qty INT NOT NULL,
    PRIMARY KEY (count_id, line_no),
    FOREIGN KEY (count_id) REFERENCES stock_count (id),
    FOREIGN KEY (warehouse_id, location_id, sku_id)
    REFERENCES stock_balance (warehouse_id, location_id, sku_id),
    CHECK (line_no = 1 AND book_qty >= 0 AND counted_qty >= 0)
) ENGINE = InnoDB;
