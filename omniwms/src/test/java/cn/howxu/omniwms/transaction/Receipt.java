package cn.howxu.omniwms.transaction;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.howxu.omniwms.mapper.StockMapper;
import cn.howxu.omniwms.model.StockBalance;

@SpringBootTest
@Testcontainers
@AutoConfigureMockMvc
public class Receipt {

    @Container
    @ServiceConnection
    static final MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StockMapper stockMapper;

    @Autowired
    MockMvc mvc;

    @Test
    void postsEachReceiptOnlyOnce() throws Exception {
        jdbc.update("INSERT INTO warehouse (id, code, name) VALUES (42, 'RCV', '收货测试仓')");
        jdbc.update("INSERT INTO warehouse_location (id, warehouse_id, code) VALUES (43, 42, '01')");
        jdbc.update("INSERT INTO sku (id, code, barcode, name, unit) VALUES (44, 'CASE', 'CASE001', '箱子', '个')");

        long first = createReceipt("R-001", 10);
        assertThat(stockMapper.findBalance(42, 43, 44)).isEmpty(); // 草稿不入账
        postReceipt(first);
        postReceipt(first);
        assertThat(stockMapper.findBalance(42, 43, 44)).contains(new StockBalance(10, 0, 10));
        assertThat(
                jdbc.queryForObject("SELECT COUNT(*) FROM stock_movement WHERE source_type='RECEIPT' AND source_id=?",
                        Integer.class, first))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT delta_on_hand FROM stock_movement WHERE source_type='RECEIPT' AND source_id=?",
                Integer.class, first)).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT status FROM receipt WHERE id=?", String.class, first))
                .isEqualTo("POSTED");

        postReceipt(createReceipt("R-002", 3)); // 另一张单入同一库位，要累加而不是覆盖
        assertThat(stockMapper.findBalance(42, 43, 44)).contains(new StockBalance(13, 0, 13));
    }

    private long createReceipt(String number, int qty) throws Exception {
        String json = """
                {"receiptNo":"%s","warehouseId":42,"locationId":43,"skuId":44,"quantity":%d}
                """.formatted(number, qty);
        String body = mvc
                .perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/receipts")
                        .contentType("application/json").content(json))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNumber())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.<Number>read(body, "$.id").longValue();
    }

    private void postReceipt(long id) throws Exception {
        mvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/receipts/{id}/post", id))
                .andExpect(status().isNoContent());
    }
}
