ALTER TABLE reservation
    DROP CHECK ck_reservation_lifecycle,
    ADD CONSTRAINT ck_reservation_lifecycle_v2 CHECK (
        (
            status IN ('RESERVED', 'PICKING', 'EXPIRED', 'SHIPPED')
            AND expires_at IS
            NOT NULL
        )
        OR (status IN ('PENDING', 'INSUFFICIENT') AND expires_at IS NULL)
    );
