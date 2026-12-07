-- 作业服务的表
CREATE TABLE pick_task (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    reservation_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    status VARCHAR(16) NOT NULL DEFAULT 'READY',
    assignee VARCHAR(96) NULL,
    UNIQUE KEY uk_task_reservation (reservation_id),
    CHECK (status IN ('READY', 'PICKING', 'DONE', 'EXPIRED'))
) ENGINE = InnoDB;

CREATE TABLE consumer_inbox (
    consumer_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (consumer_name, event_id)
) ENGINE = InnoDB;

CREATE TABLE task_action (
    operation_id VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    task_id BIGINT NOT NULL,
    action_type VARCHAR(8) NOT NULL,
    actor VARCHAR(96) NOT NULL,
    barcode VARCHAR(64) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    FOREIGN KEY (task_id) REFERENCES pick_task (id),
    KEY ix_action_pending (status, operation_id),
    CHECK (action_type IN ('CLAIM', 'SCAN')),
    CHECK (
        (action_type = 'CLAIM' AND barcode IS NULL)
        OR (action_type = 'SCAN' AND barcode IS NOT NULL)
    ),
    CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED'))
) ENGINE = InnoDB;
