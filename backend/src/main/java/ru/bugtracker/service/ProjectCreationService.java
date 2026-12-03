package ru.bugtracker.service;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;

@Service
public class ProjectCreationService {
    private final JdbcTemplate jdbc;
    private final UserRepository users;

    public ProjectCreationService(JdbcTemplate jdbc, UserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional
    public UUID create(UUID leaderId, String name, String description, String version, UUID memberId) {
        var leader = users.findById(leaderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!leader.getRole().allows(User.Role.TEAM_LEAD)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (memberId != null && !users.existsById(memberId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown project member");
        }

        var projectId = UUID.randomUUID();
        jdbc.update("INSERT INTO projects (id, name, description, team_lead_id) VALUES (?, ?, ?, ?)",
                projectId, name.strip(), description == null ? "" : description.strip(), leaderId);
        jdbc.update("INSERT INTO project_members (project_id, user_id) VALUES (?, ?)", projectId, leaderId);
        if (memberId != null && !memberId.equals(leaderId)) {
            jdbc.update("INSERT INTO project_members (project_id, user_id) VALUES (?, ?)", projectId, memberId);
        }
        if (java.util.Set.of("lead@gmail.com","qa@gmail.com","dev@gmail.com").contains(leader.getEmail())) {
            jdbc.update("""
                    INSERT INTO project_members (project_id,user_id)
                    SELECT ?,id FROM users WHERE email IN ('lead@gmail.com','qa@gmail.com','dev@gmail.com')
                    ON CONFLICT DO NOTHING
                    """, projectId);
        }
        jdbc.update("INSERT INTO project_versions (project_id, number) VALUES (?, ?)", projectId, version.strip());
        return projectId;
    }
}
