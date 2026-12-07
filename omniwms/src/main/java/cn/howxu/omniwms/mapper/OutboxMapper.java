package cn.howxu.omniwms.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface OutboxMapper {

    @Insert("""
            INSERT INTO outbox_event (event_id, order_id, payload)
                SELECT #{eventId}, r.order_id, JSON_OBJECT(
                    'eventId', #{eventId}, 'eventType', #{type}, 'schemaVersion', 1,
                    'orderId', r.order_id, 'warehouseId', r.warehouse_id,
                    'aggregateId', r.id, 'aggregateVersion', CAST(#{version} AS UNSIGNED),
                    'occurredAt', DATE_FORMAT(UTC_TIMESTAMP(6), '%Y-%m-%dT%H:%i:%s.%fZ'),
                    'traceId', CONCAT('order-', r.order_id),
                    'locationId', r.location_id, 'skuId', r.sku_id, 'quantity',r.quantity)
                FROM reservation r WHERE r.id = #{id} AND r.status = #{status}
            """)
    int appendEvent(@Param("eventId") String eventId, @Param("id") long id,
            @Param("status") String status, @Param("type") String type,
            @Param("version") int version);

    /**
     * PendingEvent
     */
    public record PendingEvent(long id, long orderId, String payload) {
    }

    @Select("""
            SELECT id, order_id AS orderId, payload
            FROM outbox_event
            WHERE sent_at IS NULL
            ORDER BY id
            LIMIT 50
            """)
    List<PendingEvent> findPending();

    @Update("""
            UPDATE outbox_event
            SET sent_at = UTC_TIMESTAMP(6)
            WHERE id = #{id} AND sent_at IS NULL
            """)
    int markSent(@Param("id") long id);
}
