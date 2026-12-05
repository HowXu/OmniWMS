ALTER TABLE outbound_order
    DROP CHECK outbound_order_chk_1,
    ADD CONSTRAINT ck_order_status CHECK (
        status IN (
            'PENDING',
            'RESERVED',
            'INSUFFICIENT',
            'INVALID',
            'PICKING',
            'EXPIRED'
        )
    );
