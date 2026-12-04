package cn.howxu.omniwms.mapper;

import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import cn.howxu.omniwms.model.StockBalance;

@Mapper
public interface StockMapper {

    @Select("""
            SELECT on_hand AS onHand,reserved,on_hand - reserved AS available
                   FROM stock_balance
                   WHERE warehouse_id = #{warehouseId}
                     AND location_id = #{locationId}
                     AND sku_id = #{skuId}
            """)
    Optional<StockBalance> findBalance(
            @Param("warehouseId") long warehouseId,
            @Param("locationId") long locationId,
            @Param("skuId") long skuId);
    // Optional.empty() 表示没找到余额行 StockBalance(0, 0, 0) 表示找到一行且库存为零
}
