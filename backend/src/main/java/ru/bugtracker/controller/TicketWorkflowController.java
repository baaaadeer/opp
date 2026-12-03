package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.Ticket;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tickets")
public class TicketWorkflowController {
    private final JdbcTemplate db;
    private final ReadAccess access;
    private final UserRepository users;

    TicketWorkflowController(JdbcTemplate db, ReadAccess access, UserRepository users) {
        this.db = db;
        this.access = access;
        this.users = users;
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Created create(@PathVariable UUID projectId,
                          @Valid @RequestBody Input input,
                          HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireMember(actor, projectId);
        requireRole(actor, User.Role.TESTER);
        db.queryForObject("SELECT id FROM projects WHERE id=? FOR UPDATE", UUID.class, projectId);
        Integer number = db.queryForObject("SELECT coalesce(max(number),0)+1 FROM tickets WHERE project_id=?",
                Integer.class, projectId);
        db.update("INSERT INTO tickets (project_id,number,title,description,creator_id) VALUES (?,?,'','',?)",
                projectId, number, actor);
        write(projectId, number, input);
        return new Created(projectId, number);
    }

    @PatchMapping("/{number}")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void edit(@PathVariable UUID projectId, @PathVariable int number,
                     @Valid @RequestBody Input input, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        var ticket = access.requireVisibleTicket(actor, projectId, number);
        var role = role(actor);
        String status = lock(projectId, number);
        if (role == User.Role.DEVELOPER) {
            UUID assignee = db.queryForObject("SELECT assignee_id FROM tickets WHERE project_id=? AND number=?",
                    UUID.class, projectId, number);
            if (!actor.equals(assignee) || !status.equals("IN_PROGRESS")) forbidden();
            db.update("""
                    UPDATE tickets SET description=?, steps_to_reproduce=?, expected_result=?
                    WHERE project_id=? AND number=?
                    """, input.description() == null ? "" : input.description(), input.steps(),
                    input.expectedResult(), projectId, number);
            return;
        }
        if (!actor.equals(ticket.getCreatorId()) && !role.managesAllRoles()) forbidden();
        write(projectId, number, input);
    }

    @DeleteMapping("/{number}")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID projectId, @PathVariable int number, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireVisibleTicket(actor, projectId, number);
        if (db.update("""
                DELETE FROM tickets WHERE project_id=? AND number=? AND (creator_id=? OR ?) AND status='DRAFT'
                """, projectId, number, actor, access.canManageDrafts(actor)) == 0) conflict();
    }

    @GetMapping("/{number}/expected-result")
    public String expectedResult(@PathVariable UUID projectId, @PathVariable int number, HttpServletRequest request) {
        access.requireVisibleTicket(access.currentUserId(request), projectId, number);
        return db.queryForObject("SELECT coalesce(expected_result,'') FROM tickets WHERE project_id=? AND number=?",
                String.class, projectId, number);
    }

    @PatchMapping("/{number}/assignment")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(@PathVariable UUID projectId, @PathVariable int number,
                       @RequestBody Assignment input, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireVisibleTicket(actor, projectId, number);
        String reason = input.reason() == null || input.reason().isBlank() ? null : input.reason().strip();
        if (role(actor) == User.Role.DEVELOPER && reason == null) badRequest();
        String status = lock(projectId, number);
        if (status.equals("CLOSED") || input.assigneeId() == null) conflict();
        validateMember(projectId, input.assigneeId());
        db.update("UPDATE tickets SET assignee_id=?, reassignment_reason=? WHERE project_id=? AND number=?",
                input.assigneeId(), reason, projectId, number);
    }

    @PostMapping("/{number}/status")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transition(@PathVariable UUID projectId, @PathVariable int number,
                           @RequestBody Transition input, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireVisibleTicket(actor, projectId, number);
        String status = lock(projectId, number);
        UUID assignee = db.queryForObject("SELECT assignee_id FROM tickets WHERE project_id=? AND number=?",
                UUID.class, projectId, number);
        switch (input.status() == null ? "" : input.status()) {
            case "IN_PROGRESS" -> {
                if ("OPEN".equals(status)) {
                    requireRole(actor, User.Role.DEVELOPER);
                    if (assignee != null && !actor.equals(assignee) && !role(actor).managesAllRoles()) forbidden();
                    if (assignee == null) assignee = actor;
                } else if ("IN_REVIEW".equals(status)) requireRole(actor, User.Role.TESTER);
                else conflict();
            }
            case "IN_REVIEW" -> {
                requireRole(actor, User.Role.DEVELOPER);
                if (!"IN_PROGRESS".equals(status)) conflict();
                if (!actor.equals(assignee) && !role(actor).managesAllRoles()) forbidden();
            }
            case "CLOSED" -> {
                requireRole(actor, User.Role.TESTER);
                if (!"IN_REVIEW".equals(status)) conflict();
            }
            default -> conflict();
        }
        db.update("""
                UPDATE tickets
                SET status=?, assignee_id=?, closed_at=CASE WHEN ?='CLOSED' THEN now() END
                WHERE project_id=? AND number=?
                """, input.status(), assignee, input.status(), projectId, number);
    }

    private String lock(UUID projectId, int number) {
        return db.queryForObject("SELECT status FROM tickets WHERE project_id=? AND number=? FOR UPDATE",
                String.class, projectId, number);
    }

    private void write(UUID projectId, int number, Input input) {
        String status = lock(projectId, number);
        if (!status.equals("DRAFT") && !status.equals("OPEN")) conflict();
        String title = input.title() == null ? "" : input.title().strip();
        if (title.isEmpty() && status.equals("OPEN")) conflict();
        if (input.assigneeId() != null) validateMember(projectId, input.assigneeId());
        if (input.versionNumber() != null && !Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM project_versions WHERE project_id=? AND number=?)",
                Boolean.class, projectId, input.versionNumber()))) badRequest();
        String reason = input.reason() == null || input.reason().isBlank() ? null : input.reason().strip();
        if ((reason == null) != (input.deadline() == null)
                || input.deadline() != null && input.deadline().toInstant().isBefore(Instant.now())) badRequest();
        db.update("""
                UPDATE tickets SET title=?, description=?, steps_to_reproduce=?, expected_result=?, status=?,
                priority=?, version_number=?, assignee_id=?, deadline=?, planning_reason=?, reassignment_reason=NULL
                WHERE project_id=? AND number=?
                """, title, input.description() == null ? "" : input.description(), input.steps(),
                input.expectedResult(), title.isEmpty() ? "DRAFT" : "OPEN",
                input.priority() == null ? null : input.priority().name(), input.versionNumber(),
                input.assigneeId(), input.deadline(), reason, projectId, number);
    }

    private void validateMember(UUID projectId, UUID id) {
        access.requireMember(id, projectId);
        requireRole(id, User.Role.DEVELOPER);
    }

    private User.Role role(UUID id) {
        return users.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED))
                .getRole();
    }

    private void requireRole(UUID id, User.Role required) {
        if (!role(id).allows(required)) forbidden();
    }

    private static void forbidden() {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private static void conflict() {
        throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    private static void badRequest() {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    public record Input(
            @Size(max = 300) String title,
            String description,
            String steps,
            String expectedResult,
            Ticket.Priority priority,
            String versionNumber,
            UUID assigneeId,
            OffsetDateTime deadline,
            String reason
    ) {
    }

    public record Created(UUID projectId, int number) {
    }

    public record Assignment(UUID assigneeId, String reason) {
    }

    public record Transition(String status) {
    }
}
