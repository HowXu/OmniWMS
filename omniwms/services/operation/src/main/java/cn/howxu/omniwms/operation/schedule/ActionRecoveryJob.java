package cn.howxu.omniwms.operation.schedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import cn.howxu.omniwms.operation.mapper.PendingActionMapper;
import cn.howxu.omniwms.operation.service.ActionExecutor;

@Component
public class ActionRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(ActionRecoveryJob.class);
    private final PendingActionMapper pending;
    private final ActionExecutor actions;
    private String cursor = "";

    public ActionRecoveryJob(PendingActionMapper pending, ActionExecutor actions) {
        this.pending = pending;
        this.actions = actions;
    }

    @Scheduled(initialDelayString = "${action.recovery-ms:5000}", fixedDelayString = "${action.recovery-ms:5000}")
    public void recover() {

        var batch = pending.after(cursor);
        if (batch.isEmpty()) {
            cursor = "";
            return;
        }

        for (var a : batch) {
            cursor = a.op();
            try {
                switch (a.type()) {
                    case "CLAIM" -> actions.claim(a.taskId(), a.op(), a.actor());
                    case "SCAN" -> actions.scan(a.taskId(), a.op(), a.actor(), a.barcode());

                }
            } catch (RuntimeException e) {
                log.warn("恢复动作失败 operationId = {}", a.op(), e);
            }
        }

    }

}
