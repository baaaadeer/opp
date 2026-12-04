package ru.bugtracker.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false, length = 320, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    protected User() {
    }

    public User(String name, Role role, String email, String passwordHash) {
        this.name = name;
        this.role = role;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public User(UUID id, String name, Role role, String email, String passwordHash) {
        this.id = id;
        this.name = name;
        this.role = role;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Role getRole() {
        return role;
    }

    public String getEmail() {
        return email;
    }

    public void updateProfile(String name, String email, String passwordHash) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public String passwordHash() {
        return passwordHash;
    }

    public enum Role {
        TEAM_LEAD, DEVELOPER, TESTER, SUPERUSER;

        public boolean allows(Role required) {
            return this == required || managesAllRoles();
        }

        public boolean managesAllRoles() {
            return this == TEAM_LEAD || this == SUPERUSER;
        }
    }
}
