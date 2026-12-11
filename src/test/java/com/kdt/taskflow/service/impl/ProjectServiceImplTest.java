package com.kdt.taskflow.service.impl;

import com.kdt.taskflow.domain.Project;
import com.kdt.taskflow.domain.ProjectStatus;
import com.kdt.taskflow.domain.User;
import com.kdt.taskflow.domain.UserRole;
import com.kdt.taskflow.domain.UserStatus;
import com.kdt.taskflow.dto.ProjectResponse;
import com.kdt.taskflow.mapper.ProjectMapper;
import com.kdt.taskflow.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProjectServiceImplTest {

    private ProjectMapper projectMapper;
    private UserMapper userMapper;
    private ProjectServiceImpl projectService;

    @BeforeEach
    void setUp() {
        projectMapper = mock(ProjectMapper.class);
        userMapper = mock(UserMapper.class);
        projectService = new ProjectServiceImpl(projectMapper, userMapper);
    }

    @Test
    void searchForUserRestrictsMemberToAffiliatedAndOwnedProjects() {
        User member = new User();
        member.setId(5L);
        member.setUsername("alice");
        member.setRole(UserRole.MEMBER);
        member.setStatus(UserStatus.ACTIVE);
        member.setProjects(List.of("1", "Mobile App"));

        Project p1 = makeProject(1L, "Alpha Portal", "bob");
        Project p2 = makeProject(2L, "Mobile App", "charlie");
        Project p3 = makeProject(3L, "Alice Owned", "alice");
        Project p4 = makeProject(4L, "Secret Executive", "ceo");

        when(userMapper.findById(5L)).thenReturn(Optional.of(member));
        when(projectMapper.search(null, null)).thenReturn(List.of(p1, p2, p3, p4));

        List<ProjectResponse> visible = projectService.searchForUser(5L, null);
        assertEquals(3, visible.size());
        assertEquals(List.of(1L, 2L, 3L), visible.stream().map(ProjectResponse::id).toList());
    }

    @Test
    void searchForUserAllowsAdminToSeeAllProjectsAndBlocksBlockedUsers() {
        User admin = new User();
        admin.setId(1L);
        admin.setUsername("kdt");
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);

        User blocked = new User();
        blocked.setId(9L);
        blocked.setUsername("banned");
        blocked.setRole(UserRole.MEMBER);
        blocked.setStatus(UserStatus.BLOCKED);

        Project secret = makeProject(4L, "Secret Executive", "ceo");

        when(userMapper.findById(1L)).thenReturn(Optional.of(admin));
        when(userMapper.findById(9L)).thenReturn(Optional.of(blocked));
        when(projectMapper.search(null, "Secret")).thenReturn(List.of(secret));

        assertEquals(1, projectService.searchForUser(1L, "Secret").size());
        assertTrue(projectService.searchForUser(9L, "Secret").isEmpty());
    }

    private Project makeProject(Long id, String name, String owner) {
        Project p = new Project();
        p.setId(id);
        p.setName(name);
        p.setOwner(owner);
        p.setStatus(ProjectStatus.ACTIVE);
        p.setDueDate(LocalDate.of(2026, 12, 31));
        return p;
    }
}
