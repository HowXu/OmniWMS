package cn.howxu.omniwms.schedule;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import cn.howxu.omniwms.mapper.OutboxMapper;

@Component
@ConditionalOnProperty(name = "outbox.enabled", havingValue = "true")
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private final OutboxMapper mapper;
    private final KafkaTemplate<String, String> kafka;

    public OutboxPublisher(OutboxMapper mapper, KafkaTemplate<String, String> kafka) {
        this.mapper = mapper;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${outbox.poll-ms:1000}")
    public void publishPending() {
        for (var event : mapper.findPending()) {
            try {
                kafka.send("wms.events.v1", Long.toString(event.orderId()), event.payload()).get(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return; // 中断
            } catch (ExecutionException | TimeoutException e) {
                log.warn("Outbox id={} 未确认", event.id(), e);
                return;
            }

            mapper.markSent(event.id());
        }

    }
}
