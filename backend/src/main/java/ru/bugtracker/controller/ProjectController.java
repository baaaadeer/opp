package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.Project;
import ru.bugtracker.entity.ProjectVersion;
import ru.bugtracker.entity.Ticket;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.ProjectRepository;
import ru.bugtracker.repository.UserRepository;
import ru.bugtracker.service.ProjectCreationService;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {
    private final ProjectRepository projects;
    private final UserRepository users;
    private final ReadAccess access;
    private final ProjectCreationService creation;
    private final JdbcTemplate db;

    public ProjectController(ProjectRepository projects, UserRepository users,
                             ReadAccess access, ProjectCreationService creation, JdbcTemplate db) {
        this.projects = projects;
        this.users = users;
        this.access = access;
        this.creation = creation;
        this.db = db;
    }

    @PostMapping
    public ResponseEntity<CreatedProject> createProject(@Valid @RequestBody NewProject input,
                                                       HttpServletRequest request) {
        UUID id = creation.create(access.currentUserId(request), input.name(), input.description(),
                input.version(), input.memberId(), input.versions(), input.memberIds(), input.memberEmails());
        return ResponseEntity.created(URI.create("/api/v1/projects/" + id)).body(new CreatedProject(id));
    }

    @GetMapping
    public List<ProjectSummary> listProjects(HttpServletRequest request) {
        UUID userId = access.currentUserId(request);
        return projects.findAllByMemberId(userId).stream()
                .map(project -> new ProjectSummary(project.getId().toString(), project.getName(),
                        project.getDescription(), project.getTeamLeadId(), members(project.getId()),
                        versions(project.getId()), statusCounts(project.getId())))
                .toList();
    }

    @GetMapping("/{projectId}")
    public ProjectDetails getProject(@PathVariable UUID projectId, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireMember(actor, projectId);
        Project project = project(projectId);
        String leader = users.findById(project.getTeamLeadId()).map(User::getName).orElse("");
        return new ProjectDetails(project.getId(), project.getName(), project.getDescription(),
                project.getTeamLeadId(), leader, statusCounts(projectId), canManage(actor, project));
    }

    @GetMapping("/{projectId}/members")
    public List<Member> listMembers(@PathVariable UUID projectId, HttpServletRequest request) {
        access.requireMember(access.currentUserId(request), projectId);
        return members(projectId);
    }

    @GetMapping("/{projectId}/versions")
    public List<Version> listVersions(@PathVariable UUID projectId, HttpServletRequest request) {
        access.requireMember(access.currentUserId(request), projectId);
        return versions(projectId);
    }

    @PatchMapping("/{projectId}")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editProject(@PathVariable UUID projectId, @Valid @RequestBody ProjectEdit input,
                            HttpServletRequest request) {
        lockManagedProject(projectId, request);
        db.update("UPDATE projects SET name=?, description=? WHERE id=?",
                input.name().strip(), input.description() == null ? "" : input.description().strip(), projectId);
    }

    @PostMapping("/{projectId}/versions")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public void addVersion(@PathVariable UUID projectId, @RequestBody VersionInput input,
                           HttpServletRequest request) {
        lockManagedProject(projectId, request);
        String number = ProjectCreationService.validVersion(input.number());
        if (db.update("""
                INSERT INTO project_versions (project_id, number) VALUES (?,?)
                ON CONFLICT DO NOTHING
                """, projectId, number) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Такая версия уже существует");
        }
    }

    @PostMapping("/{projectId}/versions/release")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void releaseVersion(@PathVariable UUID projectId, @RequestBody VersionInput input,
                               HttpServletRequest request) {
        lockManagedProject(projectId, request);
        String number = ProjectCreationService.validVersion(input.number());
        if (db.update("""
                UPDATE project_versions SET status='RELEASED', release_date=now()
                WHERE project_id=? AND number=? AND status='PLANNED'
                """, projectId, number) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Версия уже выпущена или не найдена");
        }
    }

    @PostMapping("/{projectId}/members")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public void addMember(@PathVariable UUID projectId, @RequestBody MemberInput input,
                          HttpServletRequest request) {
        lockManagedProject(projectId, request);
        if (input.email() == null || input.email().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите email участника");
        }
        UUID userId = users.findByNormalizedEmail(input.email())
                .map(User::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь с таким email не найден"));
        db.update("INSERT INTO project_members(project_id,user_id) VALUES (?,?) ON CONFLICT DO NOTHING",
                projectId, userId);
    }

    @DeleteMapping("/{projectId}/members/{userId}")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable UUID projectId, @PathVariable UUID userId,
                             HttpServletRequest request) {
        Project project = lockManagedProject(projectId, request);
        if (userId.equals(project.getTeamLeadId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Нельзя удалить руководителя проекта");
        }
        try {
            db.update("DELETE FROM project_members WHERE project_id=? AND user_id=?", projectId, userId);
        } catch (DataIntegrityViolationException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Участник связан с тикетами или исправлениями");
        }
    }

    private Project lockManagedProject(UUID projectId, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireMember(actor, projectId);
        db.queryForObject("SELECT id FROM projects WHERE id=? FOR UPDATE", UUID.class, projectId);
        Project project = project(projectId);
        if (!canManage(actor, project)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return project;
    }

    private Project project(UUID projectId) {
        return projects.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private boolean canManage(UUID actor, Project project) {
        return actor.equals(project.getTeamLeadId()) ||
                users.findById(actor).map(user -> user.getRole() == User.Role.SUPERUSER).orElse(false);
    }

    private Map<String, Long> statusCounts(UUID projectId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Ticket.Status status : Ticket.Status.values()) {
            if (status != Ticket.Status.DRAFT) counts.put(status.name(), 0L);
        }
        db.query("""
                SELECT status,count(*) AS total FROM tickets
                WHERE project_id=? AND status<>'DRAFT' GROUP BY status
                """, rs -> { counts.put(rs.getString("status"), rs.getLong("total")); }, projectId);
        return counts;
    }

    private List<Member> members(UUID projectId) {
        return db.query("""
                SELECT u.id,u.name,u.role,
                    (SELECT count(*) FROM tickets t WHERE t.project_id=pm.project_id
                        AND t.assignee_id=u.id AND t.status='IN_PROGRESS') AS in_progress
                FROM project_members pm JOIN users u ON u.id=pm.user_id
                JOIN projects p ON p.id=pm.project_id
                WHERE pm.project_id=?
                ORDER BY (u.id=p.team_lead_id) DESC,u.name,u.id
                """, (rs, row) -> new Member(rs.getObject("id", UUID.class), rs.getString("name"),
                User.Role.valueOf(rs.getString("role")), rs.getLong("in_progress")), projectId);
    }

    private List<Version> versions(UUID projectId) {
        return db.query("""
                SELECT v.number,v.status,v.release_date,
                    (SELECT count(*) FROM fixes f WHERE f.project_id=v.project_id
                        AND f.version_number=v.number AND f.review_result='ACCEPTED') AS fixes
                FROM project_versions v WHERE v.project_id=? ORDER BY v.number
                """, (rs, row) -> new Version(rs.getString("number"),
                ProjectVersion.Status.valueOf(rs.getString("status")),
                rs.getTimestamp("release_date") == null ? null : rs.getTimestamp("release_date").toInstant(),
                rs.getLong("fixes")), projectId);
    }

    public record NewProject(@NotBlank @Size(max = 200) String name, String description,
                             @Size(max = 50) String version, UUID memberId,
                             @Size(max = 100) List<String> versions, @Size(max = 100) List<UUID> memberIds,
                             @Size(max = 100) List<String> memberEmails) {}
    public record CreatedProject(UUID id) {}
    public record ProjectEdit(@NotBlank @Size(max = 200) String name, String description) {}
    public record VersionInput(String number) {}
    public record MemberInput(String email) {}
    public record ProjectSummary(String id, String project_name, String description, UUID teamLeadId,
                                 List<Member> members, List<Version> versions, Map<String, Long> statusCounts) {}
    public record ProjectDetails(UUID id, String name, String description, UUID teamLeadId, String teamLeadName,
                                 Map<String, Long> statusCounts, boolean canManage) {}
    public record Member(UUID id, String name, User.Role role, long inProgressTickets) {}
    public record Version(String number, ProjectVersion.Status status, Instant releaseDate, long fixCount) {}
}
