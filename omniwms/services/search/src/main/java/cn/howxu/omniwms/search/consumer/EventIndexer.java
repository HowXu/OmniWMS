package cn.howxu.omniwms.search.consumer;

import java.util.UUID;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import cn.howxu.omniwms.search.service.EventIndex;
import tools.jackson.databind.ObjectMapper;

@Component
public class EventIndexer {

    private final ObjectMapper json;
    private final EventIndex index;

    public EventIndexer(ObjectMapper json, EventIndex index) {
        this.json = json;
        this.index = index;
    }

    @KafkaListener(topics = "wms.events.v1", groupId = "search-events-v1")
    public void onMessage(String payload) {
        var event = json.readTree(payload);
        var eventId = UUID.fromString(event.required("eventId").asString());
        index.put(eventId, payload);
    }

}
