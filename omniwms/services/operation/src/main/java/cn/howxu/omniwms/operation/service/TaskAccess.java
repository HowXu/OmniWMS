package cn.howxu.omniwms.operation.service;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.operation.mapper.TaskMapper;

@Service
public class TaskAccess {

    private final TaskMapper mapper;

    public TaskAccess(TaskMapper mapper) {
        this.mapper = mapper;
    }

    public String workerFor(long taskId, Jwt jwt) {
        String actor = jwt.getSubject();

        if (!"WORKER".equals(jwt.getClaimAsString("role")) || actor == null || actor.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        Long warehouse = mapper.warehouseOf(taskId);

        if (warehouse == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        var allowed = jwt.getClaimAsStringList("warehouses");

        if (allowed == null || !allowed.contains(warehouse.toString())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        return actor;
    }
}
