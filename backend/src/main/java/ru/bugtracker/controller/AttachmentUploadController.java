package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tickets/{ticketNumber}/attachments")
public class AttachmentUploadController {
    private final ReadAccess access;
    private final JdbcTemplate db;

    AttachmentUploadController(ReadAccess access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional(rollbackFor = IOException.class)
    public void upload(@PathVariable UUID projectId, @PathVariable int ticketNumber,
                       @RequestParam("files") MultipartFile[] files, HttpServletRequest request) throws IOException {
        int number = nextNumber(projectId, ticketNumber, request);
        for (var file : files) {
            String name = file.getOriginalFilename();
            if (name == null || name.isBlank() || name.length() > 300 || file.isEmpty()
                    || name.codePoints().anyMatch(Character::isISOControl)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            String extension = name.toLowerCase(Locale.ROOT);
            String type = extension.endsWith(".log") ? "LOG"
                    : extension.matches(".*\\.(png|jpe?g|gif|webp)$") ? "SCREENSHOT" : "FILE";
            db.update("""
                    INSERT INTO attachments (project_id,ticket_number,number,name,type,file_key,file_content)
                    VALUES (?,?,?,?,?,?,?)
                    """, projectId, ticketNumber, number++, name, type, UUID.randomUUID().toString(), file.getBytes());
        }
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public void addLink(@PathVariable UUID projectId, @PathVariable int ticketNumber,
                        @RequestBody CommitLink input, HttpServletRequest request) {
        String url = input.url() == null ? "" : input.url().strip();
        try {
            var uri = URI.create(url);
            if (url.length() > 2000 || uri.getHost() == null
                    || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        db.update("""
                INSERT INTO attachments (project_id,ticket_number,number,name,type,url)
                VALUES (?,?,?,?,'COMMIT_LINK',?)
                """, projectId, ticketNumber, nextNumber(projectId,ticketNumber,request), "Коммит / MR", url);
    }

    private int nextNumber(UUID projectId, int ticketNumber, HttpServletRequest request) {
        access.requireVisibleTicket(access.currentUserId(request), projectId, ticketNumber);
        String status = db.queryForObject("SELECT status FROM tickets WHERE project_id=? AND number=? FOR UPDATE",
                String.class, projectId, ticketNumber);
        if ("CLOSED".equals(status)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return db.queryForObject("""
                SELECT coalesce(max(number),0)+1 FROM attachments WHERE project_id=? AND ticket_number=?
                """, Integer.class, projectId, ticketNumber);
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
                    .filename(rs.getString("name"), StandardCharsets.UTF_8)
                    .build();
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .body(rs.getBytes("file_content"));
        }, projectId, ticketNumber, number);
    }
}
