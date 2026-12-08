package cn.howxu.omniwms.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.InventorySecurity;
import cn.howxu.omniwms.model.Reservation;
import cn.howxu.omniwms.service.ReservationService;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {
    private final ReservationService service;

    public record Scan(String barcode) {
    }

    public record PickState(long id, long orderId, String status) {
    }

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    @PostMapping
    public Reservation reserve(@RequestBody Reservation.Request request) {
        return service.reserve(request);
    }

    @GetMapping("/by-order/{orderId}")
    public Reservation find(@PathVariable("orderId") long orderId, @AuthenticationPrincipal Jwt jwt) {
        var row = service.find(orderId);
        InventorySecurity.requireWarehouse(jwt, row.warehouseId());
        return row;
    }

    @PostMapping("/by-order/{orderId}/pick")
    public ResponseEntity<?> pick(@PathVariable("orderId") long orderId) {
        try {
            return ResponseEntity.ok(service.pick(orderId));
        } catch (ResponseStatusException e) {
            if (!e.getStatusCode().equals(HttpStatus.CONFLICT)) {
                throw e;
            }
            var row = service.find(orderId);
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new PickState(row.id(), row.orderId(), row.status()));
        }
    }

    @PostMapping("/by-order/{orderId}/ship")
    public Reservation ship(@PathVariable("orderId") long orderId, @RequestBody Scan scan) {
        return service.ship(orderId, scan.barcode());
    }
}
