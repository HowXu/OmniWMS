-- V4 中第一个 CHECK 检查 quantity > 0，第二个才是状态约束。
-- 只替换第二个，保留数量约束。
ALTER TABLE reservation
    DROP CHECK reservation_chk_2,
    ADD CONSTRAINT ck_reservation_lifecycle CHECK (
        (
            status IN ('RESERVED', 'PICKING', 'EXPIRED')
            AND expires_at IS NOT NULL
        )
        OR (status IN ('PENDING', 'INSUFFICIENT') AND expires_at IS NULL)
    ),
    ADD INDEX ix_reservation_due (status, expires_at, order_id);
