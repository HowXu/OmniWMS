package cn.howxu.omniwms.fulfillment.consumer;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import cn.howxu.omniwms.fulfillment.mapper.OrderMapper;
import tools.jackson.databind.ObjectMapper;

@Component
public class OrderEventConsumer {

    private final ObjectMapper json;
    private final OrderMapper mapper;

    public OrderEventConsumer(ObjectMapper json, OrderMapper mapper) {
        this.json = json;
        this.mapper = mapper;
    }

    @KafkaListener(topics = "wms.events.v1", groupId = "fulfillment-order", autoStartup = "${order.events-enabled:false}", properties = "auto.offset.reset=earliest")
    @Transactional
    public void onMessage(String payload) {
        var e = json.readTree(payload);
        String status = switch (e.required("eventType").asString()) {
            case "PickingStarted" -> "PICKING";
            case "StockShipped" -> "SHIPPED";
            case "ReservationExpired" -> "EXPIRED";
            default -> null;
        };

        if (status == null)
            return;

        if (e.required("schemaVersion").asInt() != 1) {
            throw new IllegalArgumentException("不支持的库存事件版本");
        }

        try {
            mapper.recordEvent(e.required("eventId").asString());
        } catch (DuplicateKeyException d) {
            return;
        }

        mapper.advance(e.required("orderId").asLong(), e.required("warehouseId").asLong(),
                e.required("aggregateId").asLong(), status);
    }
}
