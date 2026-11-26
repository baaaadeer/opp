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
@Table(name = "attachments")
public class Attachment {

    @EmbeddedId
    private Key id;

    @Column(nullable = false, length = 300)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt;

    @Column(name = "file_key", length = 500)
    private String fileKey;

    @Column(length = 2000)
    private String url;

    protected Attachment() {
    }

    public Attachment(Key id, String name, Type type, Instant addedAt, String fileKey, String url) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.addedAt = addedAt;
        this.fileKey = fileKey;
        this.url = url;
    }

    public Key getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Type getType() {
        return type;
    }

    public Instant getAddedAt() {
        return addedAt;
    }

    public String getFileKey() {
        return fileKey;
    }

    public String getUrl() {
        return url;
    }

    @Embeddable
    public record Key(
            @Column(name = "project_id", nullable = false) UUID projectId,
            @Column(name = "ticket_number", nullable = false) int ticketNumber,
            @Column(nullable = false) int number
    ) implements Serializable {
    }

    public enum Type {
        LOG, SCREENSHOT, FILE, COMMIT_LINK
    }
}
