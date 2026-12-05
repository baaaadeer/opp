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
@Table(name = "tickets")
public class Ticket {

    @EmbeddedId
    private Key id;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "steps_to_reproduce", columnDefinition = "text")
    private String stepsToReproduce;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Priority priority;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    private Instant deadline;

    @Column(name = "planning_reason", columnDefinition = "text")
    private String planningReason;

    @Column(name = "reassignment_reason", columnDefinition = "text")
    private String reassignmentReason;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "creator_id", nullable = false)
    private UUID creatorId;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Column(name = "version_number", length = 50)
    private String versionNumber;

    protected Ticket() {
    }

    public Ticket(Key id, String title, String description, UUID creatorId, Instant createdAt) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.creatorId = creatorId;
        this.createdAt = createdAt;
    }

    public Key getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getStepsToReproduce() {
        return stepsToReproduce;
    }

    public Status getStatus() {
        return status;
    }

    public Priority getPriority() {
        return priority;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public String getPlanningReason() {
        return planningReason;
    }

    public String getReassignmentReason() {
        return reassignmentReason;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getCreatorId() {
        return creatorId;
    }

    public UUID getAssigneeId() {
        return assigneeId;
    }

    public String getVersionNumber() {
        return versionNumber;
    }

    @Embeddable
    public record Key(
            @Column(name = "project_id", nullable = false) UUID projectId,
            @Column(nullable = false) int number
    ) implements Serializable {
    }

    public enum Status {
        DRAFT, OPEN, IN_PROGRESS, IN_REVIEW, CLOSED
    }

    public enum Priority {
        LOW, MEDIUM, HIGH, CRITICAL
    }
}
