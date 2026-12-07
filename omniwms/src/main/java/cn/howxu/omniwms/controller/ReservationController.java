package cn.howxu.omniwms.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.model.Reservation;
import cn.howxu.omniwms.service.ReservationService;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {
    private final ReservationService service;

    public record Scan(String barcode) {
    }

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    @PostMapping
    public Reservation reserve(@RequestBody Reservation.Request request) {
        return service.reserve(request);
    }

    @GetMapping("/by-order/{orderId}")
    public Reservation find(@PathVariable("orderId") long orderId) {
        return service.find(orderId);
    }

    @PostMapping("/by-order/{orderId}/pick")
    public Reservation pick(@PathVariable("orderId") long orderId) {
        return service.pick(orderId);
    }

    @PostMapping("/by-order/{orderId}/ship")
    public Reservation ship(@PathVariable("orderId") long orderId, @RequestBody Scan scan) {
        return service.ship(orderId, scan.barcode());
    }
}
