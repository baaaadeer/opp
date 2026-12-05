package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import ru.bugtracker.entity.Attachment;
import ru.bugtracker.entity.Fix;
import ru.bugtracker.repository.FixRepository;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tickets/{ticketNumber}")
public class TicketResourcesController {

    private final FixRepository fixes;
    private final JdbcTemplate db;
    private final ReadAccess access;

    TicketResourcesController(FixRepository fixes, JdbcTemplate db, ReadAccess access) {
        this.fixes = fixes;
        this.db = db;
        this.access = access;
    }

    @GetMapping("/fixes")
    public List<FixDetails> listFixes(
            @PathVariable UUID projectId, @PathVariable int ticketNumber, HttpServletRequest request
    ) {
        access.requireVisibleTicket(access.currentUserId(request), projectId, ticketNumber);
        return fixes.findAllByIdProjectIdAndIdTicketNumberOrderByIdNumber(projectId, ticketNumber).stream()
                .map(fix -> new FixDetails(
                        fix.getId().number(), fix.getDescription(), fix.getDeveloperId(), fix.getVersionNumber(),
                        fix.getCreatedAt(), fix.getSubmittedAt(), fix.getReviewResult(), fix.getReviewComment(),
                        fix.getReviewerId(), fix.getReviewedAt(), fix.isLegacySubmission()
                ))
                .toList();
    }

    @GetMapping("/attachments")
    public List<AttachmentDetails> listAttachments(
            @PathVariable UUID projectId, @PathVariable int ticketNumber, HttpServletRequest request
    ) {
        access.requireVisibleTicket(access.currentUserId(request), projectId, ticketNumber);
        return db.query("""
                SELECT number,name,type,added_at,url,fix_number,added_by,octet_length(file_content) AS size
                FROM attachments WHERE project_id=? AND ticket_number=? ORDER BY number
                """, (rs, row) -> new AttachmentDetails(rs.getInt("number"), rs.getString("name"),
                Attachment.Type.valueOf(rs.getString("type")), rs.getTimestamp("added_at").toInstant(),
                rs.getString("url"), rs.getObject("size", Integer.class),
                rs.getObject("added_by", UUID.class), rs.getObject("fix_number", Integer.class)),
                projectId, ticketNumber);
    }

    public record FixDetails(
            int number, String description, UUID developerId, String versionNumber, Instant createdAt,
            Instant submittedAt, Fix.ReviewResult reviewResult, String reviewComment, UUID reviewerId,
            Instant reviewedAt, boolean legacySubmission
    ) {}

    public record AttachmentDetails(int number, String name, Attachment.Type type, Instant addedAt,
                                    String url, Integer size, UUID addedBy, Integer fixNumber) {}
}
