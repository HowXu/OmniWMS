package cn.howxu.omniwms.operation.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.operation.service.ActionExecutor;
import cn.howxu.omniwms.operation.service.ClaimService;
import cn.howxu.omniwms.operation.service.TaskAccess;

@RestController
@RequestMapping("/api/tasks")
public class ScanController {
    public record Scan(String operationId, String barcode) {

    }

    private static final Logger log = LoggerFactory.getLogger(ScanController.class);

    private final ActionExecutor actions;
    private final TaskAccess access;

    public ScanController(ActionExecutor actions, TaskAccess access) {
        this.actions = actions;
        this.access = access;
    }

    @PostMapping("/{id}/scan")
    public ResponseEntity<ClaimService.Ticket> scan(@PathVariable("id") long id, @RequestBody Scan req,
            @AuthenticationPrincipal Jwt jwt) {
        String actor = access.workerFor(id, jwt);
        var ticket = actions.scan(id, req.operationId(), actor, req.barcode());
        return ResponseEntity.status(switch (ticket.actionStatus()) {
            case "CONFIRMED" -> 200;
            case "REJECTED" -> 409;
            default -> 202;
        }).body(ticket);
    }

}
