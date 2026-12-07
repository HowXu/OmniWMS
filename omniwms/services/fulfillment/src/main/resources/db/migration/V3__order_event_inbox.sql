ALTER TABLE outbound_order
    DROP CHECK ck_order_status,
    ADD CONSTRAINT ck_order_status_v3 CHECK (
        status IN
        (
            'PENDING',
            'RESERVED',
            'INSUFFICIENT',
            'INVALID',
            'PICKING',
            'EXPIRED',
            'SHIPPED'
        )
    );

CREATE TABLE order_event_inbox (
    consumer_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (consumer_name, event_id)
) ENGINE = InnoDB;
