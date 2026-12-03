package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.ProjectVersion;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.ProjectRepository;
import ru.bugtracker.repository.ProjectVersionRepository;
import ru.bugtracker.repository.UserRepository;
import ru.bugtracker.service.ProjectCreationService;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectRepository projects;
    private final UserRepository users;
    private final ProjectVersionRepository versions;
    private final ReadAccess access;
    private final ProjectCreationService creation;

    public ProjectController(
            ProjectRepository projects, UserRepository users, ProjectVersionRepository versions,
            ReadAccess access, ProjectCreationService creation
    ) {
        this.projects = projects;
        this.users = users;
        this.versions = versions;
        this.access = access;
        this.creation = creation;
    }

    @PostMapping
    public ResponseEntity<CreatedProject> createProject(@Valid @RequestBody NewProject input,
                                                       HttpServletRequest request) {
        var id = creation.create(access.currentUserId(request), input.name(), input.description(),
                input.version(), input.memberId());
        return ResponseEntity.created(URI.create("/api/v1/projects/" + id)).body(new CreatedProject(id));
    }

    public record NewProject(@NotBlank @Size(max = 200) String name, String description,
                             @NotBlank @Size(max = 50) String version, UUID memberId) {
    }

    public record CreatedProject(UUID id) {
    }

    @GetMapping
    public List<ProjectSummary> listProjects(HttpServletRequest request) {
        var userId = access.currentUserId(request);
        return projects.findAllByMemberId(userId).stream()
                .map(project -> new ProjectSummary(
                        project.getId().toString(),
                        project.getName()
                ))
                .toList();
    }

    @GetMapping("/{projectId}")
    public ProjectDetails getProject(@PathVariable UUID projectId, HttpServletRequest request) {
        access.requireMember(access.currentUserId(request), projectId);
        var project = projects.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new ProjectDetails(project.getId(), project.getName(), project.getDescription(), project.getTeamLeadId());
    }

    @GetMapping("/{projectId}/members")
    public List<Member> listMembers(@PathVariable UUID projectId, HttpServletRequest request) {
        access.requireMember(access.currentUserId(request), projectId);
        return users.findAllByProjectId(projectId).stream()
                .map(user -> new Member(user.getId(), user.getName(), user.getRole()))
                .toList();
    }

    @GetMapping("/{projectId}/versions")
    public List<Version> listVersions(@PathVariable UUID projectId, HttpServletRequest request) {
        access.requireMember(access.currentUserId(request), projectId);
        return versions.findAllByIdProjectIdOrderByIdNumber(projectId).stream()
                .map(version -> new Version(version.getId().number(), version.getStatus(), version.getReleaseDate()))
                .toList();
    }

    public record ProjectSummary(String id, String project_name) {
    }

    public record ProjectDetails(UUID id, String name, String description, UUID teamLeadId) {
    }

    public record Member(UUID id, String name, User.Role role) {
    }

    public record Version(String number, ProjectVersion.Status status, Instant releaseDate) {
    }
}
