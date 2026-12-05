package cn.howxu.omniwms.ledger;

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

import com.jayway.jsonpath.JsonPath;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Testcontainers
@AutoConfigureMockMvc
class StockL {
    @Container
    @ServiceConnection
    static final MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MockMvc mvc;

    // 不加测试级 @Transactional：每个 HTTP 请求的提交与回滚边界和真实调用一致。
    @Test
    void countsOnlyWarehouseAOnce() throws Exception {
        sku(101);
        warehouse(1);
        warehouse(2);
        receive(1, 101, "A1", 10);
        receive(2, 101, "B1", 5);
        long id = draft(1, 101, 9);
        assertThat(onHand(1, 101)).isEqualTo(10);
        confirm(id, 204);
        confirm(id, 204);
        assertThat(onHand(1, 101)).isEqualTo(9);
        assertThat(onHand(2, 101)).isEqualTo(5);
        assertThat(deltas(id)).containsExactly(-1);
        assertThat(jdbc.queryForObject("SELECT status FROM stock_count WHERE id=?", String.class, id))
                .isEqualTo("POSTED");
    }

    @Test
    void rejectsLossBelowReservedAndRollsBackStatus() throws Exception {
        sku(102);
        warehouse(3);
        receive(3, 102, "C1", 10);
        jdbc.update("UPDATE stock_balance SET reserved=8 WHERE warehouse_id=3 AND location_id=3 AND sku_id=102");
        long id = draft(3, 102, 7);
        confirm(id, 409);
        assertThat(onHand(3, 102)).isEqualTo(10);
        assertThat(jdbc.queryForObject(
                "SELECT reserved FROM stock_balance WHERE warehouse_id=3 AND location_id=3 AND sku_id=102",
                Integer.class)).isEqualTo(8);
        assertThat(deltas(id)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT status FROM stock_count WHERE id=?", String.class, id))
                .isEqualTo("DRAFT");
    }

    @Test
    void keepsReceiptsThatArrivedAfterCounting() throws Exception {
        sku(103);
        warehouse(4);
        receive(4, 103, "D1", 10);
        long id = draft(4, 103, 9);
        receive(4, 103, "D2", 3);
        confirm(id, 204);
        assertThat(onHand(4, 103)).isEqualTo(12); // 13 + (9 - 10)，不是覆盖成 9
        assertThat(deltas(id)).containsExactly(-1);
    }

    @Test
    void allowsCountingZeroAndPostingANoDifferenceCount() throws Exception {
        sku(104);
        warehouse(5);
        receive(5, 104, "E1", 2);
        confirm(draft(5, 104, 0), 204);
        assertThat(onHand(5, 104)).isZero();
        long id = draft(5, 104, 0);
        confirm(id, 204);
        assertThat(deltas(id)).containsExactly(0);
    }

    private void warehouse(int id) {
        jdbc.update("INSERT INTO warehouse (id, code, name) VALUES (?, ?, '测试仓')", id, "W" + id);
        jdbc.update("INSERT INTO warehouse_location (id, warehouse_id, code) VALUES (?, ?, '01')", id, id);
    }

    private void sku(int id) {
        jdbc.update("INSERT INTO sku (id, code, barcode, name, unit) VALUES (?, ?, ?, '纸箱', '个')", id, "S" + id,
                "BC" + id);
    }

    private void receive(int wh, int sku, String no, int qty) throws Exception {
        long id = create("/api/receipts", """
                {"warehouseId":%d,"locationId":%d,"skuId":%d,"receiptNo":"%s","quantity":%d}
                """.formatted(wh, wh, sku, no, qty));
        mvc.perform(post("/api/receipts/{id}/post", id)).andExpect(status().isNoContent());
    }

    private long draft(int wh, int sku, int qty) throws Exception {
        return create("/api/counts", """
                {"warehouseId":%d,"locationId":%d,"skuId":%d,"countedQty":%d,"reason":"月末复盘"}
                """.formatted(wh, wh, sku, qty));
    }

    private long create(String path, String json) throws Exception {
        var response = mvc.perform(post(path).contentType("application/json").content(json))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return JsonPath.<Number>read(response.getContentAsString(), "$.id").longValue();
    }

    private void confirm(long id, int expected) throws Exception {
        mvc.perform(post("/api/counts/{id}/post", id)).andExpect(status().is(expected));
    }

    private int onHand(int wh, int sku) {
        return jdbc.queryForObject(
                "SELECT on_hand FROM stock_balance WHERE warehouse_id=? AND location_id=? AND sku_id=?",
                Integer.class, wh, wh, sku);
    }

    private java.util.List<Integer> deltas(long id) {
        return jdbc.queryForList("SELECT delta_on_hand FROM stock_movement WHERE source_type='COUNT' AND source_id=?",
                Integer.class, id);
    }
}
