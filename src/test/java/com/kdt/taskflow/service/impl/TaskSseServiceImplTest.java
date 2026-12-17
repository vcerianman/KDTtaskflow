package com.kdt.taskflow.service.impl;

import com.kdt.taskflow.domain.Project;
import com.kdt.taskflow.domain.ProjectStatus;
import com.kdt.taskflow.domain.TaskPriority;
import com.kdt.taskflow.domain.TaskStatus;
import com.kdt.taskflow.domain.User;
import com.kdt.taskflow.domain.UserRole;
import com.kdt.taskflow.domain.UserStatus;
import com.kdt.taskflow.dto.TaskResponse;
import com.kdt.taskflow.exception.ResourceNotFoundException;
import com.kdt.taskflow.mapper.ProjectMapper;
import com.kdt.taskflow.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskSseServiceImplTest {

    private UserMapper userMapper;
    private ProjectMapper projectMapper;
    private Deque<SseEmitter> emitterQueue;
    private TaskSseServiceImpl taskSseService;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        projectMapper = mock(ProjectMapper.class);
        emitterQueue = new ArrayDeque<>();
        taskSseService = new TaskSseServiceImpl(userMapper, projectMapper) {
            @Override
            SseEmitter createEmitter() {
                SseEmitter queued = emitterQueue.pollFirst();
                return queued != null ? queued : mock(SseEmitter.class);
            }
        };
    }

    @Test
    void subscribeValidatesProjectIdUserAffiliationAndProjectExistence() {
        assertThrows(IllegalArgumentException.class, () -> taskSseService.subscribe(null, "alice"));
        assertThrows(AccessDeniedException.class, () -> taskSseService.subscribe(1L, null));

        User outsider = makeUser(10L, "outsider", UserRole.MEMBER, UserStatus.ACTIVE, List.of("2"));
        Project project1 = makeProject(1L, "Alpha", "ownerUser");
        when(userMapper.findByUsername("outsider")).thenReturn(Optional.of(outsider));
        when(projectMapper.findById(1L)).thenReturn(Optional.of(project1));
        when(projectMapper.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> taskSseService.subscribe(99L, "outsider"));
        assertThrows(AccessDeniedException.class, () -> taskSseService.subscribe(1L, "outsider"));
        assertEquals(0, taskSseService.getActiveSubscriberCount());
    }

    @Test
    void subscribeAllowsAffiliatedByIdOrNameOwnerAndAdmin() throws Exception {
        Project project1 = makeProject(1L, "Alpha", "ownerUser");
        Project project2 = makeProject(2L, "Beta", "ownerUser");
        when(projectMapper.findById(1L)).thenReturn(Optional.of(project1));
        when(projectMapper.findById(2L)).thenReturn(Optional.of(project2));

        User byId = makeUser(1L, "byId", UserRole.MEMBER, UserStatus.ACTIVE, List.of("1"));
        User byName = makeUser(2L, "byName", UserRole.MEMBER, UserStatus.ACTIVE, List.of("beta"));
        User owner = makeUser(3L, "ownerUser", UserRole.MEMBER, UserStatus.ACTIVE, List.of());
        User admin = makeUser(4L, "admin", UserRole.ADMIN, UserStatus.ACTIVE, List.of());

        when(userMapper.findByUsername("byId")).thenReturn(Optional.of(byId));
        when(userMapper.findByUsername("byName")).thenReturn(Optional.of(byName));
        when(userMapper.findByUsername("ownerUser")).thenReturn(Optional.of(owner));
        when(userMapper.findByUsername("admin")).thenReturn(Optional.of(admin));

        SseEmitter e1 = mock(SseEmitter.class);
        SseEmitter e2 = mock(SseEmitter.class);
        SseEmitter e3 = mock(SseEmitter.class);
        SseEmitter e4 = mock(SseEmitter.class);
        emitterQueue.addAll(List.of(e1, e2, e3, e4));

        assertSame(e1, taskSseService.subscribe(1L, "byId"));
        assertSame(e2, taskSseService.subscribe(2L, "byName"));
        assertSame(e3, taskSseService.subscribe(1L, "ownerUser"));
        assertSame(e4, taskSseService.subscribe(2L, "admin"));

        assertEquals(4, taskSseService.getActiveSubscriberCount());
        verify(e1, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        verify(e2, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        verify(e3, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        verify(e4, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void broadcastsCreatedUpdatedDeletedOnlyToMatchingProjectAndCleansUpDeadEmitters() throws Exception {
        Project project1 = makeProject(1L, "Alpha", "alice");
        Project project2 = makeProject(2L, "Beta", "bob");
        User alice = makeUser(1L, "alice", UserRole.MEMBER, UserStatus.ACTIVE, List.of("1"));
        User bob = makeUser(2L, "bob", UserRole.MEMBER, UserStatus.ACTIVE, List.of("2"));

        when(projectMapper.findById(1L)).thenReturn(Optional.of(project1));
        when(projectMapper.findById(2L)).thenReturn(Optional.of(project2));
        when(userMapper.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(userMapper.findByUsername("bob")).thenReturn(Optional.of(bob));

        SseEmitter p1Emitter = mock(SseEmitter.class);
        SseEmitter p2Emitter = mock(SseEmitter.class);
        emitterQueue.addAll(List.of(p1Emitter, p2Emitter));

        taskSseService.subscribe(1L, "alice");
        taskSseService.subscribe(2L, "bob");

        TaskResponse task1 = new TaskResponse(10L, 1L, "T1", "desc", TaskStatus.TODO,
                TaskPriority.HIGH, "alice", "alice", LocalDate.of(2026, 12, 20),
                OffsetDateTime.now(), OffsetDateTime.now());
        taskSseService.broadcastCreated(task1);
        taskSseService.broadcastUpdated(task1);
        taskSseService.broadcastDeleted(10L, 1L);

        // p1Emitter receives 1 handshake + 3 events = 4 sends; p2Emitter receives only 1 handshake
        verify(p1Emitter, times(4)).send(any(SseEmitter.SseEventBuilder.class));
        verify(p2Emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));

        // Failure during broadcast removes dead emitter for project 1
        doThrow(new IOException("broken pipe")).when(p1Emitter).send(any(SseEmitter.SseEventBuilder.class));
        taskSseService.broadcastUpdated(task1);
        assertEquals(1, taskSseService.getActiveSubscriberCount());

        // Failure during heartbeat removes dead emitter for project 2
        doThrow(new IOException("timeout")).when(p2Emitter).send(any(SseEmitter.SseEventBuilder.class));
        taskSseService.sendHeartbeat();
        assertEquals(0, taskSseService.getActiveSubscriberCount());

        verify(p2Emitter, never()).complete();
    }

    private User makeUser(Long id, String username, UserRole role, UserStatus status, List<String> projects) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setRole(role);
        u.setStatus(status);
        u.setProjects(projects);
        u.setDeleted(false);
        return u;
    }

    private Project makeProject(Long id, String name, String owner) {
        Project p = new Project();
        p.setId(id);
        p.setName(name);
        p.setOwner(owner);
        p.setStatus(ProjectStatus.ACTIVE);
        return p;
    }
}
