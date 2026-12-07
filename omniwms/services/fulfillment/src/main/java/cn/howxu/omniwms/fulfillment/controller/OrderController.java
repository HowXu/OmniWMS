package cn.howxu.omniwms.fulfillment.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
            @RequestBody Order.Request request) {
        Order order = service.place(key, request);
        return ResponseEntity.status(order.status().equals("PENDING") ? 202 : 200).body(order);
    }

    @GetMapping("/{id}")
    public Order find(@PathVariable("id") long id) {
        return service.find(id);
    }

}
