package ru.bugtracker.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "project_members")
public class ProjectMember {

    @EmbeddedId
    private Key id;

    protected ProjectMember() {
    }

    public ProjectMember(Key id) {
        this.id = id;
    }

    public Key getId() {
        return id;
    }

    @Embeddable
    public record Key(
            @Column(name = "project_id", nullable = false) UUID projectId,
            @Column(name = "user_id", nullable = false) UUID userId
    ) implements Serializable {
    }
}
