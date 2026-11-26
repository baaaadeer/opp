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
@Table(name = "project_versions")
public class ProjectVersion {

    @EmbeddedId
    private Key id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.PLANNED;

    @Column(name = "release_date")
    private Instant releaseDate;

    protected ProjectVersion() {
    }

    public ProjectVersion(Key id) {
        this.id = id;
    }

    public Key getId() {
        return id;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getReleaseDate() {
        return releaseDate;
    }

    @Embeddable
    public record Key(
            @Column(name = "project_id", nullable = false) UUID projectId,
            @Column(nullable = false, length = 50) String number
    ) implements Serializable {
    }

    public enum Status {
        PLANNED, RELEASED
    }
}
