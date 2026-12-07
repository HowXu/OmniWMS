package cn.howxu.omniwms.fulfillment.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import cn.howxu.omniwms.fulfillment.model.Order;

@Mapper
public interface OrderMapper {
    String SELECT = """
            SELECT id, warehouse_id AS warehouseId, location_id AS locationId, sku_id AS skuId,
                   quantity, status, reservation_id AS reservationId
            FROM outbound_order JOIN outbound_order_line ON order_id=id AND line_no=1
            """;

    @Insert("""
            INSERT INTO outbound_order (warehouse_id, request_key) VALUES (#{wh}, #{key})
            ON DUPLICATE KEY UPDATE id=LAST_INSERT_ID(id)
            """)
    void claim(@Param("key") String key, @Param("wh") long wh);

    // 新单返回生成的ID 重放由上面的LAST INSERT返回原单号
    @Select("SELECT LAST_INSERT_ID()")
    long claimedId();

    @Insert("""
            INSERT INTO outbound_order_line (order_id, line_no, location_id, sku_id, quantity)
            VALUES (#{id}, 1, #{r.locationId}, #{r.skuId}, #{r.quantity})
            ON DUPLICATE KEY UPDATE line_no=outbound_order_line.line_no
            """)
    void claimLine(@Param("id") long id, @Param("r") Order.Request request);

    @Select(SELECT + "WHERE id = #{id}")
    Order find(long id);

    @Update("""
            UPDATE outbound_order SET status=#{status}, reservation_id=#{rid}
            WHERE id=#{id} AND status='PENDING'
            """)
    int finish(@Param("id") long id, @Param("status") String status, @Param("rid") Long reservationId);

    @Select(SELECT + "WHERE status = 'PENDING' AND id > #{after} ORDER BY id LIMIT 20")
    List<Order> pendingAfter(long after);

    @Insert("""
            INSERT INTO order_event_inbox (consumer_name, event_id)
            VALUES ('fulfillment-order', #{eventId})
            """)
    void recordEvent(@Param("eventId") String eventId);

    @Update("""
            UPDATE outbound_order
            SET status = #{status}, reservation_id = #{rid}
            WHERE id = #{id} AND warehouse_id = #{wh}
              AND (reservation_id IS NULL OR reservation_id = #{rid})
              AND (status IN ('PENDING','RESERVED')
                   OR (status = 'PICKING' AND #{status} = 'SHIPPED'))
            """)
    int advance(@Param("id") long id, @Param("wh") long warehouseId,
            @Param("rid") long reservationId, @Param("status") String status);
}
