package com.kdt.taskflow.service.impl;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.kdt.taskflow.domain.Project;
import com.kdt.taskflow.domain.ProjectStatus;
import com.kdt.taskflow.domain.User;
import com.kdt.taskflow.domain.UserRole;
import com.kdt.taskflow.domain.UserStatus;
import com.kdt.taskflow.dto.ProjectRequest;
import com.kdt.taskflow.dto.ProjectResponse;
import com.kdt.taskflow.exception.ResourceNotFoundException;
import com.kdt.taskflow.mapper.ProjectMapper;
import com.kdt.taskflow.mapper.UserMapper;
import com.kdt.taskflow.service.ProjectService;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class ProjectServiceImpl implements ProjectService {

    private final ProjectMapper projectMapper;
    private final UserMapper userMapper;

    public ProjectServiceImpl(ProjectMapper projectMapper, UserMapper userMapper) {
        this.projectMapper = projectMapper;
        this.userMapper = userMapper;
    }

    @Override
    @Transactional
    public ProjectResponse create(ProjectRequest request) {
        Project project = request.toDomain();
        projectMapper.insert(project);              // sau khi insert, project.id được gán
        // Đọc lại để lấy created_at/updated_at do DB set → trả về bản ghi đầy đủ
        return getById(project.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectResponse getById(Long id) {
        Project project = projectMapper.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cannot find project id=" + id));
        return ProjectResponse.from(project);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponse> search(ProjectStatus status, String keyword) {
        return projectMapper.search(status, keyword)
                .stream()
                .map(ProjectResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponse> searchForUser(Long userId, String query) {
        if (userId == null) {
            return List.of();
        }
        User user = userMapper.findById(userId).orElse(null);
        if (user == null || user.isDeleted() || user.getStatus() == UserStatus.BLOCKED) {
            return List.of();
        }

        String keyword = (query != null && !query.isBlank()) ? query.trim() : null;
        List<Project> candidates = projectMapper.search(null, keyword);

        if (user.getRole() == UserRole.ADMIN || user.getRole() == UserRole.GOD) {
            return candidates.stream()
                    .map(ProjectResponse::from)
                    .toList();
        }

        String username = user.getUsername() != null ? user.getUsername().trim() : "";
        Set<String> affiliatedValues = new HashSet<>();
        if (user.getProjects() != null) {
            for (String p : user.getProjects()) {
                if (p != null && !p.isBlank()) {
                    affiliatedValues.add(p.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        return candidates.stream()
                .filter(p -> isAffiliatedProject(p, username, affiliatedValues))
                .map(ProjectResponse::from)
                .toList();
    }

    private boolean isAffiliatedProject(Project project, String username, Set<String> affiliatedValues) {
        if (!username.isEmpty() && project.getOwner() != null
                && project.getOwner().trim().equalsIgnoreCase(username)) {
            return true;
        }
        if (project.getId() != null && affiliatedValues.contains(String.valueOf(project.getId()))) {
            return true;
        }
        return project.getName() != null
                && affiliatedValues.contains(project.getName().trim().toLowerCase(Locale.ROOT));
    }

    @Override
    @Transactional
    public ProjectResponse update(Long id, ProjectRequest request) {
        Project existing = projectMapper.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cannot find project id=" + id));

        if (request.name() != null && !request.name().isBlank()) {
            existing.setName(request.name().trim());
        }

        if (request.description() != null) {
            existing.setDescription(request.description().trim());
        }

        if (request.status() != null) {
            existing.setStatus(request.status());
        }

        if (request.owner() != null && !request.owner().isBlank()) {
            existing.setOwner(request.owner().trim());
        }

        if (request.startDate() != null) {
            existing.setStartDate(request.startDate());
        }

        if (request.dueDate() != null) {
            existing.setDueDate(request.dueDate());
        }

        int affected = projectMapper.update(existing);
        if (affected == 0) {
            // update trả 0 dòng nghĩa là id không tồn tại
            throw new ResourceNotFoundException("Cannot find project id=" + id);
        }
        return getById(id);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        int affected = projectMapper.deleteById(id);
        if (affected == 0) {
            throw new ResourceNotFoundException("Cannot find project id=" + id);
        }
    }
}