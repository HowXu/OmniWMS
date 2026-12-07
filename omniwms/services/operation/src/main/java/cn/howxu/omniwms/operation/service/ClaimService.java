package cn.howxu.omniwms.operation.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.operation.mapper.ClaimMapper;

@Service
public class ClaimService {
    public record Ticket(long orderId, long reservationId, String actionStatus) {
    }

    private final ClaimMapper mapper;

    public ClaimService(ClaimMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public Ticket begin(long taskId, String op, String actor) {
        if (op == null || !op.matches("[A-Za-z0-9_-]{1,96}") || actor == null || actor.isBlank()
                || actor.length() > 96) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "错误的参数");
        }

        var task = mapper.lockTask(taskId);
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
        }

        // 识别重试 本人重试时 assignee本来就有值
        var old = mapper.findAction(op);
        if (old != null) {
            if (old.taksId() != taskId || !old.actionType().equals("CLAIM") || !actor.equals(old.actor())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "同一操作不能更换任务 动作和领取者");
            }

            return new Ticket(task.orderId(), task.reservationId(), old.status());
        }

        if (!task.status().equals("READY") || task.assignee() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该任务不可领取或已经被领取");
        }

        try {
            mapper.insertClaim(op, taskId, actor);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "操作号已经被其它任务使用", e);
        }

        mapper.assign(taskId, actor);
        return new Ticket(task.orderId(), task.reservationId(), "PENDING");
    }

    @Transactional 
    public Ticket finish(long id, String op, boolean picked) {
        var task = mapper.lockTask(id);

        mapper.finishClaim(id, op, picked ? "PICKING" : "EXPIRED", picked ? "CONFIRMED" : "REJECTED");

        return new Ticket(task.orderId(), task.reservationId(), mapper.findAction(op).status());
    }
}
