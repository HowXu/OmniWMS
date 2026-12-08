package cn.howxu.omniwms.fulfillment.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authorization.method.AuthorizeReturnObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.fulfillment.model.Order;
import cn.howxu.omniwms.fulfillment.service.OrderService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Order> place(
            @RequestHeader("Idempotency-key") String key,
            @RequestBody Order.Request request,
            @AuthenticationPrincipal Jwt jwt) {
        if (!"WORKER".equals(jwt.getClaimAsString("role"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        requireWarehouse(jwt, request.warehouseId());
        Order order = service.place(key, request);
        return ResponseEntity.status(order.status().equals("PENDING") ? 202 : 200).body(order);
    }

    @GetMapping("/{id}")
    public Order find(@PathVariable("id") long id, @AuthenticationPrincipal Jwt jwt) {
        Order order = service.find(id);
        var allowed = jwt.getClaimAsStringList("warehouses");

        if (allowed == null || !allowed.contains(Long.toString(order.warehouseId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return order;
    }

    private static void requireWarehouse(Jwt jwt, long warehouseId) {
        var allowed = jwt.getClaimAsStringList("warehouses");
        if (allowed == null || !allowed.contains(Long.toString(warehouseId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

}
