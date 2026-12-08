package cn.howxu.omniwms.transaction;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import cn.howxu.omniwms.mapper.StockMapper;
import cn.howxu.omniwms.model.StockBalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Testcontainers
@AutoConfigureMockMvc
public class Stock {

    @Container // 自动控制测试容器开启与关闭
    @ServiceConnection // 临时连接交付个Spring
    static final MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StockMapper stockMapper;

    @Autowired
    MockMvc mvc;

    @Test
    @Transactional
    void readsAvailableStockForTheRequestedLocation() throws Exception {
        // 固定 ID
        jdbc.update("INSERT INTO warehouse (id, code, name) VALUES (1, 'A', 'A仓')");
        jdbc.update("INSERT INTO warehouse_location (id, warehouse_id, code) VALUES (11, 1, 'A-01')");
        jdbc.update("INSERT INTO sku (id, code, barcode, name, unit) VALUES (21,'BOX', 'BOX-001', '纸箱', '个')");
        jdbc.update("""
                INSERT INTO stock_balance (warehouse_id, location_id, sku_id, on_hand, reserved)
                VALUES (1, 11, 21, 10, 3)
                """);
        assertThat(stockMapper.findBalance(1, 11, 21)).contains(new StockBalance(10, 3, 7));
        assertThat(stockMapper.findBalance(2, 11, 21)).isEmpty();

        mvc.perform(get("/api/stock")
                .param("warehouseId", "1").param("locationId", "11").param("skuId", "21"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/stock")
                .with(jwt().jwt(j -> j.claim("warehouses", java.util.List.of("2"))))
                .param("warehouseId", "1").param("locationId", "11").param("skuId", "21"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/stock")
                .with(jwt().jwt(j -> j.claim("warehouses", java.util.List.of("1"))))
                .param("warehouseId", "1")
                .param("locationId", "11")
                .param("skuId", "21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(10))
                .andExpect(jsonPath("$.reserved").value(3))
                .andExpect(jsonPath("$.available").value(7));

        mvc.perform(get("/api/stock")
                .with(jwt().jwt(j -> j.claim("warehouses", java.util.List.of("2"))))
                .param("warehouseId", "2")
                .param("locationId", "11")
                .param("skuId", "21"))
                .andExpect(status().isNotFound());

    }
}
