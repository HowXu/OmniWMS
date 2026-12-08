package cn.howxu.omniwms.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.InventorySecurity;
import cn.howxu.omniwms.mapper.StockMapper;
import cn.howxu.omniwms.model.StockBalance;

@RestController
public class StockController {
    private final StockMapper stockMapper;

    public StockController(StockMapper stockMapper) {
        this.stockMapper = stockMapper;
    }

    @GetMapping("/api/stock")
    public ResponseEntity<StockBalance> getStock(
            @RequestParam("warehouseId") long warehouseId,
            @RequestParam("locationId") long locationId,
            @RequestParam("skuId") long skuId,
            @AuthenticationPrincipal Jwt jwt) {
        InventorySecurity.requireWarehouse(jwt, warehouseId);
        return ResponseEntity.of(stockMapper.findBalance(warehouseId, locationId, skuId));
    }
}
