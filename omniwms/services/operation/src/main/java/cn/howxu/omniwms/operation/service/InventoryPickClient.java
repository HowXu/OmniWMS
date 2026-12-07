package cn.howxu.omniwms.operation.service;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class InventoryPickClient {

    public record Reply(long id, long orderId, String status) {

    }

    private static final Logger log = LoggerFactory.getLogger(InventoryPickClient.class);
    private static final String PATH = "/api/reservations/by-order/{id}";
    private final RestClient http;

    public InventoryPickClient(@Value("${inventory.base-url:http://localhost:8080}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2000);
        http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public Reply ship(long orderId, String barcode) {
        return http.post().uri("PATH" + "/ship", orderId).body(Map.of("barcode", barcode)).retrieve().body(Reply.class);
    }

    public Reply pick(long orderId) {
        try {
            try {
                return http.post().uri(PATH + "/pick", orderId).retrieve().body(Reply.class);
            } catch (HttpClientErrorException.Conflict c) {
                return http.get().uri(PATH, orderId).retrieve().body(Reply.class);
            }
        } catch (RestClientException e) {
            log.warn("库存结果领取未确认 orderId={}", orderId, e);
            return null;
        }
    }
}
