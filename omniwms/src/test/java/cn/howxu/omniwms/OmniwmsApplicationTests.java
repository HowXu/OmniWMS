package cn.howxu.omniwms;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import cn.howxu.omniwms.inventory.StockBalance;
import cn.howxu.omniwms.inventory.StockMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class OmniwmsApplicationTests {
    @Container // 自动控制测试容器开启与关闭
    @ServiceConnection // 临时连接交付个Spring
    static final MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StockMapper stockMapper;

    @Test
    void contextLoads() {
        // 连通性测试
        Integer migrations = jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history
                WHERE version = '1' AND success = 1
                """, Integer.class);
        assertThat(migrations).isEqualTo(1);
    }

    @Test
    void readsAvailableStockForTheRequestedLocation() {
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
    }

}
