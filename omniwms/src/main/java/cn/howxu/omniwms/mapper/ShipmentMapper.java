package cn.howxu.omniwms.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import cn.howxu.omniwms.model.Reservation;

@Mapper
public interface ShipmentMapper {
    @Select("""
            SELECT EXISTS(
                SELECT 1 FROM sku WHERE id = #{skuId} AND BINARY barcode = #{barcode}
            )
            """)
    boolean matchesBarcode(@Param("skuId") long skuId, @Param("barcode") String barcode);

    @Update("""
            UPDATE reservation SET status = 'SHIPPED'
            WHERE id = #{id} AND status = 'PICKING'
            """)
    int markShipped(@Param("id") long id);

    @Update("""
            UPDATE stock_balance
                SET on_hand = on_hand - #{quantity}, reserved = reserved - #{quantity}
                    WHERE warehouse_id = #{warehouseId} AND location_id = #{locationId}
                    AND sku_id = #{skuId}
                    AND on_hand >= #{quantity} AND reserved >= #{quantity}
            """)
    int deduct(Reservation row);

    @Insert("""
            INSERT INTO stock_movement (warehouse_id, location_id, sku_id, source_type, source_id,
                source_line, delta_on_hand, delta_reserved)
                VALUES (#{warehouseId}, #{locationId}, #{skuId}, 'SHIPMENT', #{id}, 1, -#{quantity}, -#{quantity})
            """)
    void appendShipment(Reservation row);
}
