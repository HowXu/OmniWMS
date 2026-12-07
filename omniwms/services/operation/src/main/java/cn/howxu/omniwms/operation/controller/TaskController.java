package cn.howxu.omniwms.operation.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.operation.service.ActionExecutor;
import cn.howxu.omniwms.operation.service.ClaimService;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {
    public record ClaimRequest(String operationId, String actor) {
    }

    private final ActionExecutor actions;

    public TaskController(ActionExecutor actions) {
        this.actions = actions;
    }

    @PostMapping("/{id}/claim")
    public ResponseEntity<ClaimService.Ticket> claim(@PathVariable("id") long id, @RequestBody ClaimRequest req) {
        var ticket = actions.claim(id, req.operationId(), req.actor());
        return ResponseEntity.status(switch (ticket.actionStatus()) {
            case "CONFIRMED" -> 200;
            case "REJECTED" -> 409;
            default -> 202;
        }).body(ticket);
    }
}
