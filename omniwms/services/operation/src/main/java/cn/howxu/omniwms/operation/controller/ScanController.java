package cn.howxu.omniwms.operation.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import cn.howxu.omniwms.operation.service.ClaimService;
import cn.howxu.omniwms.operation.service.InventoryPickClient;
import cn.howxu.omniwms.operation.service.ScanService;

@RestController
@RequestMapping("/api/tasks")
public class ScanController {
    public record Scan(String operationId, String actor, String barcode) {

    }

    private static final Logger log = LoggerFactory.getLogger(ScanController.class);
    private final ScanService scans;
    private final InventoryPickClient inventory;

    public ScanController(InventoryPickClient inventory, ScanService scans) {
        this.scans = scans;
        this.inventory = inventory;
    }

    public ResponseEntity<ClaimService.Ticket> scan(@PathVariable("id") long id, @RequestBody Scan req) {
        var ticket = scans.begin(id, req.operationId(), req.actor(), req.barcode());
        if (ticket.actionStatus().equals("PENDING")) {
            try {
                var r = inventory.ship(ticket.orderId(), req.barcode());
                if (r != null && r.id() == ticket.reservationId() && r.orderId() == ticket.orderId()
                        && r.status().equals("SHIPPED")) {
                    ticket = scans.finish(id, req.operationId(), true);
                }
            } catch (HttpClientErrorException e) {
                ticket = scans.finish(id, req.operationId(), false);
            } catch (RestClientException e) {
                log.warn("扫码结果待确认，operationId={}", req.operationId(), e);
            }
        }

        return ResponseEntity.status(switch (ticket.actionStatus()) {
            case "CONFIRMED" -> 200;
            case "REJECTED" -> 409;
            default -> 202;
        }).body(ticket);
    }

}
