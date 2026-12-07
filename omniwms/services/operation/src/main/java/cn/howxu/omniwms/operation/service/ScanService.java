package cn.howxu.omniwms.operation.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.operation.mapper.ClaimMapper;
import cn.howxu.omniwms.operation.mapper.ScanMapper;
import cn.howxu.omniwms.operation.service.ClaimService.Ticket;

@Service
public class ScanService {

    private final ClaimMapper tasks;
    private final ScanMapper scans;

    public ScanService(ClaimMapper tasks, ScanMapper scans) {
        this.tasks = tasks;
        this.scans = scans;
    }

    @Transactional 
    public Ticket begin(long id, String op, String actor, String barcode) {
        if (op == null || !op.matches("[A-Za-z0-9_-]{1,96}")
                || actor == null || actor.isBlank() || actor.length() > 96
                || barcode == null || barcode.isBlank() || barcode.length() > 64) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "扫码参数无效");
        }
        var task = tasks.lockTask(id);
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");

        }
        var old = scans.find(op);
        if (old != null) {
            if (old.taskId() != id || !"SCAN".equals(old.type())
                    || !actor.equals(old.actor()) ||
                    !barcode.equals(old.barcode())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "操作号已用于其他请求");
            }

            return new Ticket(task.orderId(), task.reservationId(), old.status());
        }

        if (!actor.equals(task.assignee()) || !task.status().equals("PICKING") || scans.hasPending(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "非领取人 任务不在拣货中或已有待确认扫描");

        }

        try {
            scans.insert(id, op, actor, barcode);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "操作号已被占用", e);
        }

        return new Ticket(task.orderId(), task.reservationId(), "PENDING");
    }

    @Transactional
    public Ticket finish(long id, String op, boolean ok) {
        var task = tasks.lockTask(id);
        scans.finish(id, op, ok);
        return new Ticket(task.orderId(), task.reservationId(), scans.find(op).status());
    }

}
