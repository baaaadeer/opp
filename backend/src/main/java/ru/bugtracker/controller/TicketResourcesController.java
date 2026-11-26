package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.bugtracker.entity.Attachment;
import ru.bugtracker.entity.Fix;
import ru.bugtracker.repository.AttachmentRepository;
import ru.bugtracker.repository.FixRepository;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tickets/{ticketNumber}")
public class TicketResourcesController {

    private final FixRepository fixes;
    private final AttachmentRepository attachments;
    private final ReadAccess access;

    TicketResourcesController(FixRepository fixes, AttachmentRepository attachments, ReadAccess access) {
        this.fixes = fixes;
        this.attachments = attachments;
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
                        fix.getReviewerId(), fix.getReviewedAt()
                ))
                .toList();
    }

    @GetMapping("/attachments")
    public List<AttachmentDetails> listAttachments(
            @PathVariable UUID projectId, @PathVariable int ticketNumber, HttpServletRequest request
    ) {
        access.requireVisibleTicket(access.currentUserId(request), projectId, ticketNumber);
        return attachments.findAllByIdProjectIdAndIdTicketNumberOrderByIdNumber(projectId, ticketNumber).stream()
                .map(attachment -> new AttachmentDetails(
                        attachment.getId().number(), attachment.getName(), attachment.getType(),
                        attachment.getAddedAt(), attachment.getUrl()
                ))
                .toList();
    }

    public record FixDetails(
            int number, String description, UUID developerId, String versionNumber, Instant createdAt,
            Instant submittedAt, Fix.ReviewResult reviewResult, String reviewComment, UUID reviewerId,
            Instant reviewedAt
    ) {
    }

    public record AttachmentDetails(int number, String name, Attachment.Type type, Instant addedAt, String url) {
    }
}
