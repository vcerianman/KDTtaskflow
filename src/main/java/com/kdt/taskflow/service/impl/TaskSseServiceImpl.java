package com.kdt.taskflow.service.impl;

import com.kdt.taskflow.domain.Project;
import com.kdt.taskflow.domain.User;
import com.kdt.taskflow.domain.UserRole;
import com.kdt.taskflow.domain.UserStatus;
import com.kdt.taskflow.dto.TaskResponse;
import com.kdt.taskflow.exception.ResourceNotFoundException;
import com.kdt.taskflow.mapper.ProjectMapper;
import com.kdt.taskflow.mapper.UserMapper;
import com.kdt.taskflow.service.TaskSseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class TaskSseServiceImpl implements TaskSseService {

    private static final Logger log = LoggerFactory.getLogger(TaskSseServiceImpl.class);

    private static final long SSE_TIMEOUT = 30 * 60 * 1000L; // 30 minutes
    private static final long RECONNECT_TIME = 3000L; // 3 seconds

    private final UserMapper userMapper;
    private final ProjectMapper projectMapper;
    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> emittersByProject = new ConcurrentHashMap<>();

    public TaskSseServiceImpl(UserMapper userMapper, ProjectMapper projectMapper) {
        this.userMapper = userMapper;
        this.projectMapper = projectMapper;
    }

    SseEmitter createEmitter() {
        return new SseEmitter(SSE_TIMEOUT);
    }

    @Override
    public SseEmitter subscribe(Long projectId, String username) {
        if (projectId == null) {
            throw new IllegalArgumentException("projectId is required");
        }
        if (username == null || username.isBlank()) {
            throw new AccessDeniedException("Authentication is required");
        }

        User user = userMapper.findByUsername(username)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (user.isDeleted() || user.getStatus() == UserStatus.BLOCKED) {
            throw new AccessDeniedException("Access denied");
        }

        Project project = projectMapper.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Cannot find project id=" + projectId));

        verifyProjectAffiliation(user, project);

        SseEmitter emitter = createEmitter();
        emitter.onCompletion(() -> removeEmitter(projectId, emitter));
        emitter.onTimeout(() -> {
            removeEmitter(projectId, emitter);
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        });
        emitter.onError(throwable -> {
            log.warn("Task SSE error: projectId={}, user={}, error={}",
                    projectId, username, throwable.getMessage());
            removeEmitter(projectId, emitter);
        });

        emittersByProject.compute(projectId, (id, list) -> {
            CopyOnWriteArrayList<SseEmitter> target = (list != null) ? list : new CopyOnWriteArrayList<>();
            target.add(emitter);
            return target;
        });

        String subscriberId = UUID.randomUUID().toString();
        log.info("Task SSE client connected: id={}, user={}, projectId={}, activeSubscribers={}",
                subscriberId, username, projectId, getActiveSubscriberCount());

        try {
            Map<String, Object> handshake = new LinkedHashMap<>();
            handshake.put("eventType", "CONNECTED");
            handshake.put("projectId", projectId);
            handshake.put("username", username);
            handshake.put("timestamp", OffsetDateTime.now().toString());

            emitter.send(SseEmitter.event()
                    .id(subscriberId)
                    .name("CONNECTED")
                    .reconnectTime(RECONNECT_TIME)
                    .data(handshake, MediaType.APPLICATION_JSON));
        } catch (IOException | RuntimeException e) {
            log.warn("Failed to send initial handshake to task SSE client id={}: {}",
                    subscriberId, e.getMessage());
            removeEmitter(projectId, emitter);
        }

        return emitter;
    }

    private void verifyProjectAffiliation(User user, Project project) {
        if (user.getRole() == UserRole.ADMIN || user.getRole() == UserRole.GOD) {
            return;
        }
        String username = user.getUsername() != null ? user.getUsername().trim() : "";
        if (!username.isEmpty() && project.getOwner() != null
                && project.getOwner().trim().equalsIgnoreCase(username)) {
            return;
        }
        if (user.getProjects() != null) {
            String projectIdStr = project.getId() != null ? String.valueOf(project.getId()) : null;
            String projectNameLower = project.getName() != null
                    ? project.getName().trim().toLowerCase(Locale.ROOT)
                    : null;
            for (String entry : user.getProjects()) {
                if (entry == null || entry.isBlank()) {
                    continue;
                }
                String trimmed = entry.trim();
                if (projectIdStr != null && trimmed.equals(projectIdStr)) {
                    return;
                }
                if (projectNameLower != null && trimmed.toLowerCase(Locale.ROOT).equals(projectNameLower)) {
                    return;
                }
            }
        }
        throw new AccessDeniedException("You are not affiliated with project id=" + project.getId());
    }

    private void removeEmitter(Long projectId, SseEmitter emitter) {
        emittersByProject.computeIfPresent(projectId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }

    @Override
    public void broadcastCreated(TaskResponse task) {
        if (task == null || task.projectId() == null) {
            return;
        }
        sendToProject(task.projectId(), "TASK_CREATED", task);
    }

    @Override
    public void broadcastUpdated(TaskResponse task) {
        if (task == null || task.projectId() == null) {
            return;
        }
        sendToProject(task.projectId(), "TASK_UPDATED", task);
    }

    @Override
    public void broadcastDeleted(Long taskId, Long projectId) {
        if (taskId == null || projectId == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("taskId", taskId);
        payload.put("projectId", projectId);
        sendToProject(projectId, "TASK_DELETED", payload);
    }

    private void sendToProject(Long projectId, String eventName, Object payload) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByProject.get(projectId);
        if (list == null || list.isEmpty()) {
            return;
        }

        String eventId = String.valueOf(System.currentTimeMillis());
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event()
                        .id(eventId)
                        .name(eventName)
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                log.debug("Failed sending task SSE event '{}' for projectId={}, removing emitter: {}",
                        eventName, projectId, ex.getMessage());
                removeEmitter(projectId, emitter);
            }
        }
    }

    @Override
    public int getActiveSubscriberCount() {
        int total = 0;
        for (CopyOnWriteArrayList<SseEmitter> list : emittersByProject.values()) {
            total += list.size();
        }
        return total;
    }

    @Scheduled(fixedDelay = 25000)
    public void sendHeartbeat() {
        if (emittersByProject.isEmpty()) {
            return;
        }

        Map<String, Object> ping = new LinkedHashMap<>();
        ping.put("eventType", "HEARTBEAT");
        ping.put("timestamp", OffsetDateTime.now().toString());

        emittersByProject.forEach((projectId, list) -> {
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event()
                            .comment("keepalive")
                            .name("HEARTBEAT")
                            .data(ping, MediaType.APPLICATION_JSON));
                } catch (Exception ex) {
                    log.debug("Task SSE heartbeat failed for projectId={}, removing emitter: {}",
                            projectId, ex.getMessage());
                    removeEmitter(projectId, emitter);
                }
            }
        });
    }
}
