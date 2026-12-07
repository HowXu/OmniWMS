package cn.howxu.omniwms.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.model.Reservation;

@Mapper
public interface ReservationMapper {

    // 让唯一键裁决同仓并发的问题
    @Insert("""
            INSERT INTO reservation (order_id, warehouse_id, location_id, sku_id, quantity)
            VALUES (#{orderId}, #{warehouseId}, #{locationId}, #{skuId}, #{quantity})
            ON DUPLICATE KEY UPDATE order_id = reservation.order_id
            """)
    void claim(Reservation.Request request);

    String BY_ORDER = """
                SELECT id, order_id AS orderId, warehouse_id AS warehouseId, location_id AS locationId,
                    sku_id AS skuId, quantity, status, expires_at AS expiresAt
                FROM reservation WHERE order_id = #{orderId}
            """;

    @Select(BY_ORDER + "FOR UPDATE")
    Reservation lockOrder(long orderId);


    @Select(BY_ORDER)
    Reservation find(long orderId);

    // 判断可用量和增加reserved在同一行和同一条update完成

    @Update("""
            UPDATE stock_balance SET reserved = reserved + #{quantity}
            WHERE warehouse_id = #{warehouseId} AND location_id = #{locationId} AND sku_id = #{skuId}
              AND on_hand - reserved >= #{quantity}
            """) // 最后这一个条件锁定超量单的出现
    int reserve(Reservation.Request request);

    @Update("""
            UPDATE reservation SET status = #{status},
                expires_at = CASE WHEN #{status} = 'RESERVED' THEN CURRENT_TIMESTAMP + INTERVAL 15 MINUTE END
            WHERE id = #{id}
            """)
    void finish(@Param("id") long id,
            @Param("status") String status);

    @Insert("""
            INSERT INTO stock_movement
                (warehouse_id, location_id, sku_id, source_type, source_id, source_line, delta_on_hand, delta_reserved)
            VALUES (#{warehouseId}, #{locationId}, #{skuId}, 'RESERVATION', #{id}, 1, 0, #{quantity})
            """)
    void appendMovement(Reservation row);

    // 返回余额行
    @Select("""
            SELECT COALESCE((
                SELECT on_hand - reserved
                FROM stock_balance
                WHERE warehouse_id = #{warehouseId}
                  AND location_id = #{locationId}
                  AND sku_id = #{skuId}
            ), 0)
            """)
    int available(Reservation.Request req);

    // ZSet的score 预占单的截止时间 单位为s
    @Select("SELECT UNIX_TIMESTAMP(expires_at) FROM reservation WHERE order_id =#{orderId}")
    long deadline(long orderId);

    @Select("SELECT UNIX_TIMESTAMP()")
    long dbNow();

    // 即使Redis故障也能从mysql取回来
    @Select("""
            SELECT order_id
            FROM reservation
            WHERE status = 'RESERVED' AND expires_at <= CURRENT_TIMESTAMP
            ORDER BY expires_at, order_id
            LIMIT 50
            """)
    List<Long> dueOrders();

    @Update("""
            UPDATE reservation SET status = 'PICKING'
            WHERE order_id = #{orderId}
              AND status = 'RESERVED'
              AND expires_at > CURRENT_TIMESTAMP
            """)
    int pick(long orderId);

    @Update("""
            UPDATE reservation SET status = 'EXPIRED'
            WHERE order_id = #{orderId}
              AND status = 'RESERVED'
              AND expires_at <= CURRENT_TIMESTAMP
            """)
    int expire(long orderId);

    // 到期解除预占
    @Update("""
            UPDATE stock_balance SET reserved = reserved - #{quantity}
            WHERE warehouse_id = #{warehouseId}
              AND location_id = #{locationId}
              AND sku_id = #{skuId}
              AND reserved >= #{quantity}
            """)
    int release(Reservation row);

    @Insert("""
            INSERT INTO stock_movement
                (warehouse_id, location_id, sku_id, source_type, source_id,
                 source_line, delta_on_hand, delta_reserved)
            VALUES
                (#{warehouseId}, #{locationId}, #{skuId}, 'EXPIRY', #{id},
                 1, 0, -#{quantity})
            """)
    void appendRelease(Reservation row);
}
