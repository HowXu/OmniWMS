package cn.howxu.omniwms.fulfillment;

import cn.howxu.omniwms.fulfillment.model.Order;
import cn.howxu.omniwms.fulfillment.service.InventoryClient;
import cn.howxu.omniwms.fulfillment.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.util.HashMap;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties="recovery.delay-ms=3600000")
@Testcontainers
class OrderRecoveryTest {
    @Container @ServiceConnection static final MySQLContainer mysql = new MySQLContainer("mysql:8.4");
    @Autowired OrderService orders;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean InventoryClient inventory;

    @Test
    void lostReplyDoesNotLoseTheOrderOrAllocateAnotherOrderId() {
        // 此测试用真实履约库，库存替身先记录成功，然后故意不给第一次调用返回结果。
        var committed = new HashMap<Long, InventoryClient.Result>();
        when(inventory.reserve(any())).thenAnswer(call -> {
            Order o = call.getArgument(0);
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(orders.find(o.id()).status()).isEqualTo("PENDING");
            if (!committed.containsKey(o.id())) {
                committed.put(o.id(), new InventoryClient.Result(81, o.id(), "RESERVED"));
                throw new ResourceAccessException("模拟库存提交后读超时");
            }
            return committed.get(o.id());
        });
        var req = new Order.Request(1, 11, 21, 1);
        var pending = orders.place("R-01", req);
        assertThat(pending.status()).isEqualTo("PENDING");
        orders.recover(); // 与实际定时器调用同一方法，测试不用等时钟
        var stored = orders.find(pending.id());
        assertThat(stored.status()).isEqualTo("RESERVED");
        assertThat(stored.reservationId()).isEqualTo(81L);
        assertThat(orders.place("R-01", req)).isEqualTo(stored);
        assertThatThrownBy(() -> orders.place("R-01", new Order.Request(1,11,21,2)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        verify(inventory, times(2)).reserve(any());
        assertThat(committed).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbound_order WHERE request_key='R-01'", Integer.class)).isOne();
    }

    @Test
    void persistsInsufficientAsAnAnswerNotATimeout() {
        when(inventory.reserve(any())).thenAnswer(call -> {
            Order o = call.getArgument(0);
            return new InventoryClient.Result(82, o.id(), "INSUFFICIENT");
        });
        var req = new Order.Request(2, 22, 21, 6);
        var order = orders.place("R-02", req);
        assertThat(order.status()).isEqualTo("INSUFFICIENT");
        assertThat(orders.place("R-02", req)).isEqualTo(order);
        verify(inventory).reserve(any());
    }
}
