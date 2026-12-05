package cn.howxu.omniwms.transaction;

import cn.howxu.omniwms.model.Reservation;
import cn.howxu.omniwms.schedule.ReservationExpiryJob;
import cn.howxu.omniwms.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "admission.enabled=true",
        "expiry.fast-ms=3600000",
        "expiry.fallback-ms=3600000"
})
@Testcontainers
class RedisReservation {
    @Container
    @ServiceConnection
    static final MySQLContainer db = new MySQLContainer("mysql:8.4");

    @Container
    static final GenericContainer<?> cache = new GenericContainer<>("redis:7.4-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void redisAddress(DynamicPropertyRegistry p) {
        p.add("spring.data.redis.host", cache::getHost);
        p.add("spring.data.redis.port", () -> cache.getMappedPort(6379));
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    StringRedisTemplate redis;
    @Autowired
    ReservationService service;
    @Autowired
    ReservationExpiryJob job;

    @Test
    void missingZsetRecoveredOnlyOnce() {
        // A 仓的 11 号库位只有 1 件货。
        jdbc.update("INSERT INTO warehouse(id,code,name) VALUES (1,'A','A仓')");
        jdbc.update("INSERT INTO warehouse_location(id,warehouse_id,code) VALUES (11,1,'01')");
        jdbc.update("INSERT INTO sku(id,code,barcode,name,unit) VALUES (21,'BOX','001','箱子','个')");
        jdbc.update("""
                INSERT INTO
                stock_balance(warehouse_id,location_id,sku_id,on_hand,reserved) VALUES (1,11,21,1,0)
                """);

        // 先证明索引确实写进去了，否则后面的“删索引”测不到东西。
        var row = service.reserve(new Reservation.Request(75, 1, 11, 21, 1));
        assertThat(row.status()).isEqualTo("RESERVED");
        String due = "wms:reservation:due";
        assertThat(redis.opsForZSet().score(due, "75")).isNotNull();

        // 不等 15 分钟：只把测试库里这张单的截止时间拨到过去。
        jdbc.update("""
                UPDATE reservation SET expires_at = CURRENT_TIMESTAMP - INTERVAL 1 SECOND
                WHERE order_id = 75
                """);
        assertThat(redis.delete(due)).isTrue();
        job.sweepRedis();
        assertThat(service.find(75).status()).isEqualTo("RESERVED");

        // Redis 没找到，MySQL 补扫能找到；再扫一轮不能多释放。
        job.sweepDataBase();
        job.sweepDataBase();

        assertThat(service.find(75).status()).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("""
                SELECT reserved FROM stock_balance
                WHERE warehouse_id=1 AND location_id=11 AND sku_id=21
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForList("""
                SELECT delta_reserved FROM stock_movement
                WHERE source_type='EXPIRY' AND source_id=?
                """, Integer.class, row.id())).containsExactly(-1);
    }
}
