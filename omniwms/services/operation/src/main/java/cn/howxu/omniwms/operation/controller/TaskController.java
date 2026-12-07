package cn.howxu.omniwms.operation.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.operation.service.ClaimService;
import cn.howxu.omniwms.operation.service.InventoryPickClient;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {
    public record ClaimRequest(String operationId, String actor) {
    }

    private final ClaimService service;
    private final InventoryPickClient client;

    public TaskController(ClaimService service, InventoryPickClient client) {
        this.service = service;
        this.client = client;
    }

    @PostMapping("/{id}/claim")
    public ResponseEntity<ClaimService.Ticket> claim(@PathVariable("id") long id, @RequestBody ClaimRequest req) {
        var ticket = service.begin(id, req.operationId(), req.actor());
        if (ticket.actionStatus().equals("PENDING")) {
            var reply = client.pick(ticket.orderId());
            if (reply != null && reply.orderId() == ticket.orderId() && reply.id() == ticket.reservationId()
                    && (reply.status().equals("PICKING") || reply.status().equals("EXPIRED"))) {
                ticket = service.finish(id, req.operationId(), reply.status().equals("PICKING"));
            }
        }

        return ResponseEntity.status(switch (ticket.actionStatus()) {
            case "CONFIRMED" -> 200;
            case "REJECTED" -> 409;
            default -> 202;
        }).body(ticket);
    }
}
