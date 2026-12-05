package cn.howxu.omniwms.fulfillment.model;

public record Order(long id,
        long warehouseId,
        long locationId,
        long skuId,
        int quantity,
        String status,
        Long reservationId) {
    public record Request(long warehouseId, long locationId, long skuId, int quantity) {

    }
}
