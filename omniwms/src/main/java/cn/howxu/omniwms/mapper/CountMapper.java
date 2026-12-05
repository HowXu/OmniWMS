package cn.howxu.omniwms.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CountMapper {
    // 暂留空 还没做JWT鉴权
    @Insert("INSERT INTO stock_count (reason, operator_name) VALUES (#{reason}, 'local-demo')")
    void insertHeader(String reason);

    @Insert("""
            INSERT INTO stock_count_line (count_id, line_no, warehouse_id, location_id, sku_id, book_qty, counted_qty)
            SELECT #{id}, 1, warehouse_id, location_id, sku_id, on_hand, #{countedQty}
            FROM stock_balance
            WHERE warehouse_id = #{warehouseId} AND location_id = #{locationId} AND sku_id = #{skuId}
            """)
    int insertLine(
            @Param("id") long id,
            @Param("warehouseId") long warehouseId,
            @Param("locationId") long locationId,
            @Param("skuId") long skuId,
            @Param("countedQty") int countedQty);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("""
                UPDATE stock_count SET status = "POSTED", posted_at= CURRENT_TIMESTAMP
                WHERE id = #{id} AND status = "DRAFT"
            """)
    int markPosted(long id);

    @Select("SELECT counted_qty - book_qty FROM stock_count_line WHERE count_id = #{id} AND line_no = 1")
    int delta(long id);

    @Update("""
                UPDATE stock_balance b JOIN stock_count_line l
                ON b.warehouse_id = l.warehouse_id AND b.location_id = l.location_id AND b.sku_id = l.sku_id
                SET b.on_hand = b.on_hand + #{delta}
                WHERE l.count_id = #{id} AND l.line_no = 1 AND b.on_hand + #{delta} >= b.reserved
            """)
    int adjust(
            @Param("id") long id,
            @Param("delta") int delta);

    @Insert("""
            INSERT INTO stock_movement (warehouse_id, location_id, sku_id, source_type, source_id, source_line, delta_on_hand, delta_reserved)
            SELECT warehouse_id, location_id, sku_id, 'COUNT', count_id, line_no, #{delta}, 0
            FROM stock_count_line WHERE count_id = #{id} AND line_no = 1
            """)
    int appendMovement(@Param("id") long id, @Param("delta") int delta);

    @Select("SELECT EXISTS(SELECT 1 FROM stock_count WHERE id = #{id})")
    boolean exists(long id);
}
