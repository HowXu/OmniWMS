package cn.howxu.omniwms.operation.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import cn.howxu.omniwms.operation.service.ClaimService.Ticket;
import cn.howxu.omniwms.operation.service.InventoryPickClient.Reply;

@Service
public class ActionExecutor {
    private static final Logger log = LoggerFactory.getLogger(ActionExecutor.class);
    private final ClaimService claims;
    private final ScanService scans;
    private final InventoryPickClient inventory;

    public ActionExecutor(ClaimService claims, ScanService scans, InventoryPickClient inventory) {
        this.claims = claims;
        this.scans = scans;
        this.inventory = inventory;
    }

    public Ticket claim(long id, String op, String actor) {
        var t = claims.begin(id, op, actor);
        if (!t.actionStatus().equals("PENDING"))
            return t;
        var r = inventory.pick(t.orderId());

        if (!matches(t, r))
            return t;

        return switch (r.status()) {
            case "PICKING" -> claims.finish(id, op, true);
            case "EXPIRED" -> claims.finish(id, op, false);
            default -> t;
        };
    }

    public Ticket scan(long id, String op, String actor, String barcode) {
        var t = scans.begin(id, op, actor, barcode);
        if (!t.actionStatus().equals("PENDING"))
            return t;

        InventoryPickClient.Reply r;

        try {
            r = inventory.ship(t.orderId(), barcode);
        } catch (HttpClientErrorException.Conflict e) {
            return scans.finish(id, op, false);
        } catch (RestClientException e) {
            log.warn("扫码回执未确认，operationId={}", op, e);
            return t;
        }

        return matches(t, r) && r.status().equals("SHIPPED") ? scans.finish(id, op, true) : t;
    }

    private boolean matches(Ticket t, Reply r) {
        return r != null && r.status() != null && r.id() == t.reservationId() && r.orderId() == t.orderId();
    }
}
