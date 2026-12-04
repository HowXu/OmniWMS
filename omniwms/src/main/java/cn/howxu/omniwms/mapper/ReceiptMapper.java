package cn.howxu.omniwms.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ReceiptMapper {

    @Insert("INSERT INTO receipt (warehouse_id, receipt_no) VALUES (#{warehouseId}, #{receiptNo})")
    void insertHeader(
            @Param("warehouseId") long warehouseId,
            @Param("receiptNo") String receiptNo);

    // 仅在同一事务内
    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Insert("""
            INSERT INTO receipt_line (receipt_id, line_no, warehouse_id, location_id, sku_id, quantity)
            VALUES (#{id}, 1, #{warehouseId}, #{locationId}, #{skuId}, #{quantity})
            """)
    void insertLine(@Param("id") long id, @Param("warehouseId") long warehouseId,
            @Param("locationId") long locationId, @Param("skuId") long skuId,
            @Param("quantity") int quantity);

    @Update("""
            UPDATE receipt SET status = 'POSTED', posted_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND status = 'DRAFT'
            """)
    int markPosted(long id);

    @Select("SELECT EXISTS(SELECT 1 FROM receipt WHERE id = #{id})")
    boolean exists(long id);

    // 无需先读后写
    @Insert("""
            INSERT INTO stock_balance (warehouse_id, location_id, sku_id, on_hand, reserved)
            SELECT l.warehouse_id, l.location_id, l.sku_id, l.quantity, 0
            FROM receipt_line l WHERE l.receipt_id = #{id}
            ON DUPLICATE KEY UPDATE on_hand = stock_balance.on_hand + l.quantity
            """)
    int addStock(long id);

    @Insert("""
            INSERT INTO stock_movement
                (warehouse_id, location_id, sku_id, source_type, source_id, source_line, delta_on_hand, delta_reserved)
            SELECT warehouse_id, location_id, sku_id, 'RECEIPT', receipt_id, line_no, quantity, 0
            FROM receipt_line WHERE receipt_id = #{id}
            """)
    int appendMovement(long id);
}
