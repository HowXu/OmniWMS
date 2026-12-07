package cn.howxu.omniwms.fulfillment.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.fulfillment.mapper.OrderMapper;
import cn.howxu.omniwms.fulfillment.model.Order;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private final OrderMapper mapper;
    private final InventoryClient inventory;
    private final TransactionTemplate tx; // 事务模版
    private long cursor;

    public OrderService(OrderMapper mapper, InventoryClient inventory, TransactionTemplate tx) {
        this.tx = tx;
        this.mapper = mapper;
        this.inventory = inventory;
    }

    // 只把单头和明细放进本地事务 先提交再调用库存
    public Order place(String key, Order.Request r) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,96}") || r.warehouseId() <= 0 || r.locationId() <= 0
                || r.skuId() <= 0 || r.quantity() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "幂等键或参数无效");
        }

        Order order = tx.execute(ignored -> {
            mapper.claim(key, r.warehouseId());
            long id = mapper.claimedId();
            mapper.claimLine(id, r);
            Order stored = mapper.find(id);
            if (stored.locationId() != r.locationId() || stored.skuId() != r.skuId()
                    || stored.quantity() != r.quantity()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "同键不同订单参数");

            }
            return stored;
        });

        return reconcile(order);
    }

    private Order reconcile(Order order) {
        if (!order.status().equals("PENDING"))
            return order;
        try {
            // 重发原orderId，库存已提交的情况下会返回原结果
            var result = inventory.reserve(order);
            if (result != null && result.orderId() == order.id() && result.id() > 0
                    && ("RESERVED".equals(result.status()) || "INSUFFICIENT".equals(result.status())
                            || "PICKING".equals(result.status()) || "EXPIRED".equals(result.status())
                            || "SHIPPED".equals(result.status()))) {
                mapper.finish(order.id(), result.status(), result.id());

            } else {
                log.warn("预占响应与订单不匹配，保持PENDING: orderId={}", order.id());
            }
        } catch (HttpClientErrorException.BadRequest iv) {
            mapper.finish(order.id(), "INVALID", null);
        } catch (RestClientException e) {
            log.warn("库存结果未知，保持PENDING: orderId={}, {}", order.id(), e.getMessage());
        }
        return find(order.id());
    }

    public Order find(long id) {
        Order order = mapper.find(id);
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "订单不存在");
        }
        return order;
    }

    @Scheduled(initialDelayString = "${recovery.delay-ms:5000}", fixedDelayString = "${recovery.delay-ms:5000}")
    public void recover() {
        var page = mapper.pendingAfter(cursor);
        if (page.isEmpty()) {
            cursor = 0;
            return;
        }

        for (Order order : page) {
            reconcile(order);
            cursor = order.id();
        }
    }
}
