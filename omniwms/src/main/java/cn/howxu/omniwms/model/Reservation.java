package cn.howxu.omniwms.model;

import java.time.LocalDateTime;

public record Reservation(long id,
        long orderId,
        long warehouseId,
        long locationId,
        long skuId,
        int quantity,
        String status,
        LocalDateTime expiresAt) {

    public record Request(long orderId,
            long warehouseId,
            long locationId,
            long skuId,
            int quantity) {
    }

}
