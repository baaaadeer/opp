package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.Ticket;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;
import ru.bugtracker.service.TicketAttachmentService;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tickets")
public class TicketWorkflowController {
    private final JdbcTemplate db;
    private final ReadAccess access;
    private final UserRepository users;
    private final TicketAttachmentService attachments;

    TicketWorkflowController(JdbcTemplate db, ReadAccess access, UserRepository users,
                             TicketAttachmentService attachments) {
        this.db = db;
        this.access = access;
        this.users = users;
        this.attachments = attachments;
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
            UUID assignee = assignee(projectId, number);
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
        String status = lock(projectId, number);
        if (!List.of("OPEN","IN_PROGRESS").contains(status) || input.assigneeId() == null) conflict();
        UUID currentAssignee = assignee(projectId, number);
        User.Role role = role(actor);
        if (!role.managesAllRoles() && !(role == User.Role.DEVELOPER && actor.equals(currentAssignee))) forbidden();
        String reason = optional(input.reason());
        if (currentAssignee != null && !currentAssignee.equals(input.assigneeId()) && reason == null) badRequest();
        if (input.assigneeId().equals(currentAssignee)) return;
        validateMember(projectId, input.assigneeId());
        db.update("""
                UPDATE tickets SET assignee_id=?, reassignment_reason=?, status='OPEN'
                WHERE project_id=? AND number=?
                """, input.assigneeId(), reason, projectId, number);
    }

    @PostMapping(value = "/{number}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional(rollbackFor = IOException.class)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transition(@PathVariable UUID projectId, @PathVariable int number,
                           @Valid @RequestBody Transition input, HttpServletRequest request) throws IOException {
        changeStatus(projectId, number, input, null, request);
    }

    @PostMapping(value = "/{number}/status", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional(rollbackFor = IOException.class)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transitionWithFiles(@PathVariable UUID projectId, @PathVariable int number,
                                    @Valid @RequestPart("transition") Transition input,
                                    @RequestPart(value = "files", required = false) MultipartFile[] files,
                                    HttpServletRequest request) throws IOException {
        changeStatus(projectId, number, input, files, request);
    }

    private void changeStatus(UUID projectId, int number, Transition input, MultipartFile[] files,
                              HttpServletRequest request) throws IOException {
        UUID actor = access.currentUserId(request);
        access.requireVisibleTicket(actor, projectId, number);
        String status = lock(projectId, number);
        UUID assignee = assignee(projectId, number);
        String target = input.status() == null ? "" : input.status();
        switch (target) {
            case "IN_PROGRESS" -> {
                if ("OPEN".equals(status)) {
                    requireRole(actor, User.Role.DEVELOPER);
                    if (assignee != null && !actor.equals(assignee) && !role(actor).managesAllRoles()) forbidden();
                    if (assignee == null) assignee = actor;
                } else if ("IN_REVIEW".equals(status)) {
                    requireRole(actor, User.Role.TESTER);
                    reviewFix(projectId, number, assignee, actor, "REJECTED", input.reviewComment(), files);
                } else conflict();
            }
            case "IN_REVIEW" -> {
                requireRole(actor, User.Role.DEVELOPER);
                if (!"IN_PROGRESS".equals(status)) conflict();
                if (!actor.equals(assignee) && !role(actor).managesAllRoles()) forbidden();
                submitFix(projectId, number, actor, input);
            }
            case "CLOSED" -> {
                requireRole(actor, User.Role.TESTER);
                if (!"IN_REVIEW".equals(status)) conflict();
                reviewFix(projectId, number, assignee, actor, "ACCEPTED", input.reviewComment(), files);
            }
            default -> conflict();
        }
        db.update("""
                UPDATE tickets SET status=?,assignee_id=?,closed_at=CASE WHEN ?='CLOSED' THEN now() END
                WHERE project_id=? AND number=?
                """, target, assignee, target, projectId, number);
    }

    private void submitFix(UUID projectId, int ticketNumber, UUID developer, Transition input) {
        String version = optional(input.versionNumber());
        if (version != null && db.queryForList("""
                SELECT number FROM project_versions WHERE project_id=? AND number=? AND status='PLANNED' FOR UPDATE
                """, String.class, projectId, version).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Выбранная версия уже выпущена или не найдена");
        }
        Integer pending = pendingFix(projectId, ticketNumber);
        String description = input.description() == null ? "" : input.description().strip();
        int fixNumber;
        if (pending == null) {
            fixNumber = nextFixNumber(projectId, ticketNumber);
            db.update("""
                    INSERT INTO fixes(project_id,ticket_number,number,description,developer_id,version_number,submitted_at)
                    VALUES (?,?,?,?,?,?,now())
                    """, projectId, ticketNumber, fixNumber, description, developer, version);
        } else {
            fixNumber = pending;
            if (db.update("""
                    UPDATE fixes SET description=?,developer_id=?,version_number=?,submitted_at=now()
                    WHERE project_id=? AND ticket_number=? AND number=? AND submitted_at IS NULL
                    """, description, developer, version, projectId, ticketNumber, fixNumber) == 0) conflict();
        }
        attachments.addLinks(projectId, ticketNumber, fixNumber, developer, input.links());
    }

    private void reviewFix(UUID projectId, int ticketNumber, UUID developer, UUID reviewer,
                           String result, String comment, MultipartFile[] files) throws IOException {
        Integer pending = pendingFix(projectId, ticketNumber);
        if (pending == null) {
            pending = nextFixNumber(projectId, ticketNumber);
            db.update("""
                    INSERT INTO fixes(project_id,ticket_number,number,description,developer_id,legacy_submission)
                    VALUES (?,?,?,'',?,true)
                    """, projectId, ticketNumber, pending, developer);
        }
        int fixNumber = pending;
        if (db.update("""
                UPDATE fixes SET review_result=?,review_comment=?,reviewer_id=?,reviewed_at=now(),
                    legacy_submission=legacy_submission OR submitted_at IS NULL
                WHERE project_id=? AND ticket_number=? AND number=? AND review_result IS NULL
                """, result, optional(comment), reviewer, projectId, ticketNumber, fixNumber) == 0) conflict();
        attachments.addFiles(projectId, ticketNumber, fixNumber, reviewer, files);
    }

    private Integer pendingFix(UUID projectId, int ticketNumber) {
        return db.queryForList("""
                SELECT number FROM fixes WHERE project_id=? AND ticket_number=? AND review_result IS NULL FOR UPDATE
                """, Integer.class, projectId, ticketNumber).stream().findFirst().orElse(null);
    }

    private int nextFixNumber(UUID projectId, int ticketNumber) {
        return db.queryForObject("""
                SELECT coalesce(max(number),0)+1 FROM fixes WHERE project_id=? AND ticket_number=?
                """, Integer.class, projectId, ticketNumber);
    }

    private String lock(UUID projectId, int number) {
        return db.queryForList("SELECT status FROM tickets WHERE project_id=? AND number=? FOR UPDATE",
                String.class, projectId, number).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private UUID assignee(UUID projectId, int number) {
        return db.queryForObject("SELECT assignee_id FROM tickets WHERE project_id=? AND number=?", UUID.class, projectId, number);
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
        String reason = optional(input.reason());
        if ((reason == null) != (input.deadline() == null)) badRequest();
        if (input.deadline() != null && input.deadline().toInstant().isBefore(Instant.now())) {
            var stored = db.queryForObject("SELECT deadline FROM tickets WHERE project_id=? AND number=?",
                    java.sql.Timestamp.class, projectId, number);
            if (stored == null || !stored.toInstant().equals(input.deadline().toInstant())) badRequest();
        }
        db.update("""
                UPDATE tickets SET title=?, description=?, steps_to_reproduce=?, expected_result=?, status=?,
                priority=?, version_number=?, assignee_id=?, deadline=?, planning_reason=?, reassignment_reason=NULL
                WHERE project_id=? AND number=?
                """, title, input.description() == null ? "" : input.description(), input.steps(),
                input.expectedResult(), title.isEmpty() ? "DRAFT" : "OPEN",
                input.priority() == null ? null : input.priority().name(), input.versionNumber(),
                input.assigneeId(), input.deadline(), reason, projectId, number);
    }

    private static String optional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private void validateMember(UUID projectId, UUID id) {
        access.requireMember(id, projectId);
        requireRole(id, User.Role.DEVELOPER);
    }

    private User.Role role(UUID id) {
        return users.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getRole();
    }

    private void requireRole(UUID id, User.Role required) {
        if (!role(id).allows(required)) forbidden();
    }

    private static void forbidden() { throw new ResponseStatusException(HttpStatus.FORBIDDEN); }
    private static void conflict() { throw new ResponseStatusException(HttpStatus.CONFLICT); }
    private static void badRequest() { throw new ResponseStatusException(HttpStatus.BAD_REQUEST); }

    public record Input(@Size(max = 300) String title, String description, String steps, String expectedResult,
                        Ticket.Priority priority, String versionNumber, UUID assigneeId,
                        OffsetDateTime deadline, String reason) {}
    public record Created(UUID projectId, int number) {}
    public record Assignment(UUID assigneeId, String reason) {}
    public record Transition(String status, String description, @Size(max = 50) String versionNumber,
                             String reviewComment, @Size(max = 100) List<String> links) {}
}
