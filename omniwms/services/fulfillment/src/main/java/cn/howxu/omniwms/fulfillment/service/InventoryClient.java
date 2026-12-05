package cn.howxu.omniwms.fulfillment.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import cn.howxu.omniwms.fulfillment.model.Order;

@Component
public class InventoryClient {
    // 这个不需要走向Spring的Service，不需要数据库, 是我们自己请求
    public record Result(long id, long orderId, String status) {
    }

    private record Request(long orderId, long warehouseId, long locationId, long skuId, int quantity) {
    }

    private final RestClient http;

    public InventoryClient(@Value("${inventory.base-url}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2000);
        http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public Result reserve(Order o) {
        return http.post().uri("/api/reservations")
                .body(new Request(o.id(), o.warehouseId(), o.locationId(), o.skuId(), o.quantity()))
                .retrieve().body(Result.class);
    }

}
