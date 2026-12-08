package cn.howxu.omniwms.operation.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TaskMapper {

    public record NewTask(long reservationId, long orderId, long warehouseId,
            long locationId, long skuId, int quantity) {
    }

    @Insert("""
            INSERT INTO consumer_inbox (consumer_name, event_id)
            VALUES ('operation-task', #{eventId})
            """)
    void record(@Param("eventId") String eventId);

    @Insert("""
            INSERT INTO pick_task (reservation_id, order_id, warehouse_id, location_id, sku_id, quantity)
                VALUES (#{reservationId}, #{orderId}, #{warehouseId}, #{locationId}, #{skuId}, #{quantity})
                ON DUPLICATE KEY UPDATE id = pick_task.id
            """)
    void createTask(NewTask task);

    @Select("SELECT warehouse_id FROM pick_task WHERE id = #{id}")
    Long warehouseOf(@Param("id") long id);
}
