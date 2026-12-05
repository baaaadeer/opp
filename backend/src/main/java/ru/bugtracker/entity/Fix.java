package ru.bugtracker.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fixes")
public class Fix {

    @EmbeddedId
    private Key id;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_result", length = 10)
    private ReviewResult reviewResult;

    @Column(name = "review_comment", columnDefinition = "text")
    private String reviewComment;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "developer_id", nullable = false)
    private UUID developerId;

    @Column(name = "version_number", length = 50)
    private String versionNumber;

    @Column(name = "reviewer_id")
    private UUID reviewerId;

    @Column(name = "legacy_submission", nullable = false)
    private boolean legacySubmission;

    public boolean isLegacySubmission() {
        return legacySubmission;
    }

    protected Fix() {
    }

    public Fix(Key id, String description, UUID developerId, String versionNumber, Instant createdAt) {
        this.id = id;
        this.description = description;
        this.developerId = developerId;
        this.versionNumber = versionNumber;
        this.createdAt = createdAt;
    }

    public Key getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public ReviewResult getReviewResult() {
        return reviewResult;
    }

    public String getReviewComment() {
        return reviewComment;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public UUID getDeveloperId() {
        return developerId;
    }

    public String getVersionNumber() {
        return versionNumber;
    }

    public UUID getReviewerId() {
        return reviewerId;
    }

    @Embeddable
    public record Key(
            @Column(name = "project_id", nullable = false) UUID projectId,
            @Column(name = "ticket_number", nullable = false) int ticketNumber,
            @Column(nullable = false) int number
    ) implements Serializable {
    }

    public enum ReviewResult {
        ACCEPTED, REJECTED
    }
}
