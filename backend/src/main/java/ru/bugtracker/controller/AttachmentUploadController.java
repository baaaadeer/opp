package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;
import ru.bugtracker.service.TicketAttachmentService;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tickets/{ticketNumber}/attachments")
public class AttachmentUploadController {
    private final ReadAccess access;
    private final JdbcTemplate db;
    private final UserRepository users;
    private final TicketAttachmentService attachments;

    AttachmentUploadController(ReadAccess access, JdbcTemplate db, UserRepository users,
                               TicketAttachmentService attachments) {
        this.access = access;
        this.db = db;
        this.users = users;
        this.attachments = attachments;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional(rollbackFor = IOException.class)
    public void upload(@PathVariable UUID projectId, @PathVariable int ticketNumber,
                       @RequestParam("files") MultipartFile[] files, HttpServletRequest request) throws IOException {
        UUID actor = lockWritableTicket(projectId, ticketNumber, request);
        attachments.addFiles(projectId, ticketNumber, null, actor, files);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public void addLink(@PathVariable UUID projectId, @PathVariable int ticketNumber,
                        @RequestBody CommitLink input, HttpServletRequest request) {
        UUID actor = lockWritableTicket(projectId, ticketNumber, request);
        attachments.addLinks(projectId, ticketNumber, null, actor, Collections.singletonList(input.url()));
    }

    @DeleteMapping("/{number}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID projectId, @PathVariable int ticketNumber,
                       @PathVariable int number, HttpServletRequest request) {
        UUID actor = lockWritableTicket(projectId, ticketNumber, request);
        var ticket = db.queryForMap("SELECT status,creator_id,assignee_id FROM tickets WHERE project_id=? AND number=?",
                projectId, ticketNumber);
        User.Role role = users.findById(actor).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getRole();
        String status = (String) ticket.get("status");
        boolean allowed = switch (status) {
            case "DRAFT", "OPEN" -> actor.equals(ticket.get("creator_id")) || role.managesAllRoles();
            case "IN_PROGRESS" -> actor.equals(ticket.get("assignee_id")) && role.allows(User.Role.DEVELOPER)
                    || role.managesAllRoles();
            default -> false;
        };
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (db.update("""
                DELETE FROM attachments WHERE project_id=? AND ticket_number=? AND number=? AND fix_number IS NULL
                """, projectId, ticketNumber, number) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Нельзя удалить вложение истории исправлений");
        }
    }

    private UUID lockWritableTicket(UUID projectId, int ticketNumber, HttpServletRequest request) {
        UUID actor = access.currentUserId(request);
        access.requireVisibleTicket(actor, projectId, ticketNumber);
        var statuses = db.queryForList("SELECT status FROM tickets WHERE project_id=? AND number=? FOR UPDATE",
                String.class, projectId, ticketNumber);
        if (statuses.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if ("CLOSED".equals(statuses.getFirst())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return actor;
    }

    public record CommitLink(String url) {}

    @GetMapping("/{number}")
    public ResponseEntity<byte[]> download(@PathVariable UUID projectId, @PathVariable int ticketNumber,
                                           @PathVariable int number, HttpServletRequest request) {
        access.requireVisibleTicket(access.currentUserId(request), projectId, ticketNumber);
        return db.query("""
                SELECT name,file_content FROM attachments
                WHERE project_id=? AND ticket_number=? AND number=? AND file_content IS NOT NULL
                """, rs -> {
            if (!rs.next()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            var disposition = ContentDisposition.attachment()
                    .filename(rs.getString("name"), StandardCharsets.UTF_8).build();
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .body(rs.getBytes("file_content"));
        }, projectId, ticketNumber, number);
    }
}
