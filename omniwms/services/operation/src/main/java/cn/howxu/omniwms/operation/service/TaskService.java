package cn.howxu.omniwms.operation.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cn.howxu.omniwms.operation.mapper.TaskMapper;

@Service
public class TaskService {
    private final TaskMapper mapper;

    public TaskService(TaskMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional 
    public void createFormEvent(String eventId, TaskMapper.NewTask task) {
        try {
            mapper.record(eventId);
        } catch (DuplicateKeyException e) {
            return;
        }
        mapper.createTask(task);
    }
}
