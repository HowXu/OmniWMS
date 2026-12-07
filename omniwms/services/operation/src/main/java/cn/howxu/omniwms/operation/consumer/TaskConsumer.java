package cn.howxu.omniwms.operation.consumer;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import cn.howxu.omniwms.operation.mapper.TaskMapper;
import cn.howxu.omniwms.operation.service.TaskService;
import tools.jackson.databind.ObjectMapper;

@Component
public class TaskConsumer {
    private final ObjectMapper json;
    private final TaskService service;

    public TaskConsumer(ObjectMapper json, TaskService service) {
        this.json = json;
        this.service = service;
    }

    @KafkaListener(topics = "wms.events.v1", groupId = "operation-task", properties = "auto.offset.reset=earliest")
    public void onMessage(String payload) {
        var e = json.readTree(payload);
        if (!e.required("eventType").stringValue().equals("ReservationCreated")) {
            return;
        }

        if (e.required("schemaVersion").asInt() != 1) {
            throw new IllegalArgumentException("不支持的ReservationCreated版本");
        }

        var task = new TaskMapper.NewTask(e.required("aggregateId").asLong(), e.required("orderId").asLong(),
                e.required("warehouseId").asLong(), e.required("locationId").asLong(), e.required("skuId").asLong(),
                e.required("quantity").asInt());
        service.createFormEvent(e.required("eventId").stringValue(), task);
    }
}
