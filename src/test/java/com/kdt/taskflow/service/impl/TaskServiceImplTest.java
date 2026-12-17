package com.kdt.taskflow.service.impl;

import com.kdt.taskflow.domain.Project;
import com.kdt.taskflow.domain.Task;
import com.kdt.taskflow.domain.TaskPriority;
import com.kdt.taskflow.domain.TaskStatus;
import com.kdt.taskflow.dto.TaskRequest;
import com.kdt.taskflow.dto.TaskResponse;
import com.kdt.taskflow.mapper.ProjectMapper;
import com.kdt.taskflow.mapper.TaskMapper;
import com.kdt.taskflow.mapper.UserMapper;
import com.kdt.taskflow.service.ProjectService;
import com.kdt.taskflow.service.TaskSseService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskServiceImplTest {

    private TaskMapper taskMapper;
    private ProjectMapper projectMapper;
    private UserMapper userMapper;
    private ProjectService projectService;
    private TaskSseService taskSseService;
    private TaskServiceImpl taskService;

    @BeforeEach
    void setUp() {
        taskMapper = mock(TaskMapper.class);
        projectMapper = mock(ProjectMapper.class);
        userMapper = mock(UserMapper.class);
        projectService = mock(ProjectService.class);
        taskSseService = mock(TaskSseService.class);
        taskService = new TaskServiceImpl(taskMapper, projectMapper, userMapper, projectService, taskSseService);
    }

    @Test
    void createBroadcastsAfterTransactionCommitOnly() {
        Project project = new Project();
        project.setId(5L);
        when(projectMapper.findById(5L)).thenReturn(Optional.of(project));

        doAnswer(inv -> {
            Task t = inv.getArgument(0);
            t.setId(42L);
            return 1;
        }).when(taskMapper).insert(any(Task.class));

        Task persisted = makeTask(42L, 5L, "Real-time task", TaskStatus.TODO);
        when(taskMapper.findById(42L)).thenReturn(Optional.of(persisted));

        TaskRequest req = new TaskRequest(null, "Real-time task", "desc",
                TaskStatus.TODO, TaskPriority.HIGH, null, null, LocalDate.of(2026, 12, 20));

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            TaskResponse created = taskService.create(5L, req);
            assertEquals(42L, created.id());
            assertEquals(5L, created.projectId());

            // Must NOT broadcast before commit
            verify(taskSseService, never()).broadcastCreated(any());

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(taskSseService).broadcastCreated(created);
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void updateSameProjectBroadcastsUpdatedAndMovingProjectBroadcastsDeletedAndCreated() {
        Task existing = makeTask(10L, 1L, "Initial", TaskStatus.TODO);
        Task updatedSameProject = makeTask(10L, 1L, "Initial", TaskStatus.IN_PROGRESS);
        when(taskMapper.findById(10L)).thenReturn(Optional.of(existing), Optional.of(updatedSameProject));
        when(taskMapper.update(any(Task.class))).thenReturn(1);

        TaskRequest dragRequest = new TaskRequest(null, null, null, TaskStatus.IN_PROGRESS, null, null, null, null);
        TaskResponse res1 = taskService.update(10L, dragRequest);
        assertEquals(TaskStatus.IN_PROGRESS, res1.status());
        verify(taskSseService).broadcastUpdated(res1);

        Project project2 = new Project();
        project2.setId(2L);
        when(projectMapper.findById(2L)).thenReturn(Optional.of(project2));
        Task movedTask = makeTask(10L, 2L, "Initial", TaskStatus.IN_PROGRESS);
        when(taskMapper.findById(10L)).thenReturn(Optional.of(updatedSameProject), Optional.of(movedTask));

        TaskRequest moveRequest = new TaskRequest(2L, null, null, null, null, null, null, null);
        TaskResponse res2 = taskService.update(10L, moveRequest);
        assertEquals(2L, res2.projectId());
        verify(taskSseService).broadcastDeleted(10L, 1L);
        verify(taskSseService).broadcastCreated(res2);
    }

    @Test
    void deleteBroadcastsDeletedWithProjectId() {
        Task existing = makeTask(77L, 3L, "To Delete", TaskStatus.TODO);
        when(taskMapper.findById(77L)).thenReturn(Optional.of(existing));
        when(taskMapper.deleteById(77L)).thenReturn(1);

        taskService.delete(77L);
        verify(taskSseService).broadcastDeleted(77L, 3L);
    }

    private Task makeTask(Long id, Long projectId, String title, TaskStatus status) {
        Task t = new Task();
        t.setId(id);
        t.setProjectId(projectId);
        t.setTitle(title);
        t.setStatus(status);
        t.setPriority(TaskPriority.MEDIUM);
        t.setCreatedAt(OffsetDateTime.now());
        t.setUpdatedAt(OffsetDateTime.now());
        return t;
    }
}
