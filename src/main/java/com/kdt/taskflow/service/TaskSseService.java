package com.kdt.taskflow.service;

import com.kdt.taskflow.dto.TaskResponse;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface TaskSseService {

    SseEmitter subscribe(Long projectId, String username);

    void broadcastCreated(TaskResponse task);

    void broadcastUpdated(TaskResponse task);

    void broadcastDeleted(Long taskId, Long projectId);

    int getActiveSubscriberCount();
}
