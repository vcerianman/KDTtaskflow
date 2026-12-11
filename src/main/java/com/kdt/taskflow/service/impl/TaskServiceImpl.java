package com.kdt.taskflow.service.impl;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.kdt.taskflow.domain.Task;
import com.kdt.taskflow.domain.TaskPriority;
import com.kdt.taskflow.domain.TaskStatus;
import com.kdt.taskflow.domain.User;
import com.kdt.taskflow.domain.UserRole;
import com.kdt.taskflow.domain.UserStatus;
import com.kdt.taskflow.dto.ProjectResponse;
import com.kdt.taskflow.dto.TaskPageResponse;
import com.kdt.taskflow.dto.TaskRequest;
import com.kdt.taskflow.dto.TaskResponse;
import com.kdt.taskflow.exception.ResourceNotFoundException;
import com.kdt.taskflow.mapper.ProjectMapper;
import com.kdt.taskflow.mapper.TaskMapper;
import com.kdt.taskflow.mapper.UserMapper;
import com.kdt.taskflow.service.ProjectService;
import com.kdt.taskflow.service.TaskService;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class TaskServiceImpl implements TaskService {

    private final TaskMapper taskMapper;
    private final ProjectMapper projectMapper;
    private final UserMapper userMapper;
    private final ProjectService projectService;

    public TaskServiceImpl(TaskMapper taskMapper,
                           ProjectMapper projectMapper,
                           UserMapper userMapper,
                           ProjectService projectService) {
        this.taskMapper = taskMapper;
        this.projectMapper = projectMapper;
        this.userMapper = userMapper;
        this.projectService = projectService;
    }

    private void validateTaskUsers(String assignee, String assigner) {
        if (assignee != null && !assignee.isBlank()) {
            userMapper.findByUsername(assignee)
                    .orElseThrow(() -> new ResourceNotFoundException("Assignee user not found: " + assignee));
        }
        if (assigner != null && !assigner.isBlank()) {
            userMapper.findByUsername(assigner)
                    .orElseThrow(() -> new ResourceNotFoundException("Assigner user not found: " + assigner));
        }
    }

    @Override
    @Transactional
    public TaskResponse create(Long projectId, TaskRequest request) {
        Long targetProjectId = projectId != null ? projectId : request.projectId();
        if (targetProjectId != null) {
            projectMapper.findById(targetProjectId)
                    .orElseThrow(() -> new ResourceNotFoundException("Cannot find task id=" + targetProjectId));
        }

        validateTaskUsers(request.assignee(), request.assigner());

        Task task = request.toDomain(targetProjectId);
        taskMapper.insert(task);
        return getById(task.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public TaskResponse getById(Long id) {
        Task task = taskMapper.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cannot find task id=" + id));
        return TaskResponse.from(task);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskResponse> getByProjectId(Long projectId) {
        if (projectId != null) {
            projectMapper.findById(projectId)
                    .orElseThrow(() -> new ResourceNotFoundException("Cannot find project id=" + projectId));
        }
        return search(null, null, projectId, null, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskResponse> search(TaskStatus status, TaskPriority priority, Long projectId, String assignee,
            String assigner, String keyword) {
        return taskMapper.search(status, priority, projectId, assignee, assigner, keyword)
                .stream()
                .map(TaskResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskResponse> searchForUser(Long userId, String query) {
        if (userId == null) {
            return List.of();
        }
        User user = userMapper.findById(userId).orElse(null);
        if (user == null || user.isDeleted() || user.getStatus() == UserStatus.BLOCKED) {
            return List.of();
        }

        String keyword = (query != null && !query.isBlank()) ? query.trim() : null;
        List<Task> candidates = taskMapper.search(null, null, null, null, null, keyword);

        if (user.getRole() == UserRole.ADMIN || user.getRole() == UserRole.GOD) {
            return candidates.stream()
                    .map(TaskResponse::from)
                    .toList();
        }

        String username = user.getUsername() != null ? user.getUsername().trim() : "";
        Set<Long> allowedProjectIds = projectService.searchForUser(userId, null).stream()
                .map(ProjectResponse::id)
                .collect(Collectors.toSet());

        return candidates.stream()
                .filter(task -> isTaskAccessible(task, username, allowedProjectIds))
                .map(TaskResponse::from)
                .toList();
    }

    private boolean isTaskAccessible(Task task, String username, Set<Long> allowedProjectIds) {
        if (task.getProjectId() != null && allowedProjectIds.contains(task.getProjectId())) {
            return true;
        }
        if (username.isEmpty()) {
            return false;
        }
        return (task.getAssignee() != null && task.getAssignee().trim().equalsIgnoreCase(username))
                || (task.getAssigner() != null && task.getAssigner().trim().equalsIgnoreCase(username));
    }

    @Override
    @Transactional
    public TaskResponse update(Long id, TaskRequest request) {
        Task existing = taskMapper.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cannot find task id=" + id));

        if (request.projectId() != null) {
            projectMapper.findById(request.projectId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cannot find project id=" + request.projectId()));
            existing.setProjectId(request.projectId());
        }

        if (request.title() != null && !request.title().isBlank()) {
            existing.setTitle(request.title().trim());
        }

        if (request.description() != null && !request.description().isBlank()) {
            existing.setDescription(request.description().trim());
        }

        if (request.status() != null) {
            existing.setStatus(request.status());
        }

        if (request.priority() != null) {
            existing.setPriority(request.priority());
        }

        if (request.assignee() != null && !request.assignee().isBlank()) {
            validateTaskUsers(request.assignee().trim(), null);
            existing.setAssignee(request.assignee().trim());
        }

        if (request.assigner() != null && !request.assigner().isBlank()) {
            validateTaskUsers(null, request.assigner().trim());
            existing.setAssigner(request.assigner().trim());
        }

        if (request.dueDate() != null) {
            existing.setDueDate(request.dueDate());
        }

        int affected = taskMapper.update(existing);
        if (affected == 0) {
            throw new ResourceNotFoundException("Cannot find task id=" + id);
        }
        return getById(id);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        int affected = taskMapper.deleteById(id);
        if (affected == 0) {
            throw new ResourceNotFoundException("Cannot find task id=" + id);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public TaskPageResponse searchPaged(
            TaskStatus status,
            TaskPriority priority,
            Long projectId,
            String assignee,
            String assigner,
            String keyword,
            Long cursor,
            int limit) {

        List<TaskResponse> rows = taskMapper.searchPaged(
                status, priority, projectId, assignee, assigner, keyword, cursor, limit + 1)
                .stream()
                .map(TaskResponse::from)
                .toList();

        boolean hasMore = rows.size() > limit;
        List<TaskResponse> items = hasMore ? rows.subList(0, limit) : rows;
        Long nextCursor = items.isEmpty() ? null : items.get(items.size() - 1).id();

        return new TaskPageResponse(items, nextCursor, hasMore);
    }

}
