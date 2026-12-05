package cn.howxu.omniwms.transaction;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.IntToLongFunction;
import cn.howxu.omniwms.model.Reservation;
import cn.howxu.omniwms.service.ReservationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Testcontainers
class ReservationConcurrency {
    @Container
    @ServiceConnection
    static final MySQLContainer mysql = new MySQLContainer("mysql:8.4");
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ReservationService service;

    @BeforeEach
    void seed() {
        // 独立测试容器，不连开发库。不要给测试加事务：其他线程要能看见已提交的库存。
        for (String table : List.of("stock_movement", "reservation", "stock_balance", "warehouse_location", "warehouse",
                "sku")) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("INSERT INTO warehouse(id,code,name) VALUES (1,'A','A'),(2,'B','B')");
        jdbc.update("INSERT INTO warehouse_location(id,warehouse_id,code) VALUES (11,1,'01'),(22,2,'01')");
        jdbc.update("INSERT INTO sku(id,code,barcode,name,unit) VALUES (21,'BOX','001','纸箱','个')");
        jdbc.update(
                "INSERT INTO stock_balance(warehouse_id,location_id,sku_id,on_hand,reserved) VALUES (1,11,21,10,0),(2,22,21,5,0)");
    }

    @Test
    void exactlyTenOfOneHundredOrdersReserveStock() throws Exception {
        var results = race(100, i -> i + 1L);
        assertThat(results).filteredOn(r -> r.status().equals("RESERVED")).hasSize(10);
        assertThat(results).filteredOn(r -> r.status().equals("INSUFFICIENT")).hasSize(90);
        assertThat(number("SELECT COUNT(*) FROM reservation")).isEqualTo(100);
        assertThat(number("SELECT reserved FROM stock_balance WHERE warehouse_id=1")).isEqualTo(10);
        assertThat(number("SELECT on_hand FROM stock_balance WHERE warehouse_id=1")).isEqualTo(10);
        assertThat(number("SELECT on_hand-reserved FROM stock_balance WHERE warehouse_id=2")).isEqualTo(5);
        assertThat(number(
                "SELECT COUNT(*) FROM stock_movement WHERE source_type='RESERVATION' AND delta_reserved=1 AND delta_on_hand=0"))
                .isEqualTo(10);

        // 补货后重放旧的失败单，仍应得到原结果，不能凭空变成新预占。
        var failed = results.stream().filter(r -> r.status().equals("INSUFFICIENT")).findFirst().orElseThrow();
        jdbc.update("UPDATE stock_balance SET on_hand=11 WHERE warehouse_id=1");
        assertThat(service.reserve(request(failed.orderId(), 1))).isEqualTo(failed);
        assertThat(number("SELECT COUNT(*) FROM stock_movement")).isEqualTo(10);
    }

    @Test
    void concurrentRetriesOfOneOrderWriteOneMovement() throws Exception {
        var results = race(20, i -> 75L);
        var first = results.getFirst();
        assertThat(results).containsOnly(first);
        assertThat(service.find(75)).isEqualTo(first);
        assertThat(first.status()).isEqualTo("RESERVED");
        assertThat(first.expiresAt()).isNotNull();
        assertThatThrownBy(() -> service.reserve(request(75, 2))).isInstanceOfSatisfying(
                ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThat(number("SELECT COUNT(*) FROM reservation")).isOne();
        assertThat(number("SELECT COUNT(*) FROM stock_movement")).isOne();
        assertThat(number("SELECT reserved FROM stock_balance WHERE warehouse_id=1")).isOne();
    }

    private static Reservation.Request request(long id, int qty) {
        return new Reservation.Request(id, 1, 11, 21, qty);
    }

    private List<Reservation> race(int n, IntToLongFunction orderId) throws Exception {
        var ready = new CountDownLatch(n);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Reservation>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                long id = orderId.applyAsLong(i);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    if (!start.await(15, TimeUnit.SECONDS))
                        throw new IllegalStateException("起跑超时");
                    return service.reserve(request(id, 1));
                }));
            }
            try {
                assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            List<Reservation> results = new ArrayList<>();
            for (var f : futures)
                results.add(f.get(30, TimeUnit.SECONDS)); // 异常不可算作售罄
            return results;
        }
    }

    private int number(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
