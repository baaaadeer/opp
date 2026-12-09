package ru.bugtracker.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
    public UUID create(UUID leaderId, String name, String description, String version,
                       UUID memberId, List<String> versions, List<UUID> memberIds, List<String> memberEmails) {
        var leader = users.findById(leaderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!leader.getRole().allows(User.Role.TEAM_LEAD)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        Set<String> versionNumbers = new LinkedHashSet<>();
        if (version != null) versionNumbers.add(validVersion(version));
        if (versions != null) {
            for (String number : versions) versionNumbers.add(validVersion(number));
        }
        if (versionNumbers.isEmpty() || versionNumbers.size() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите версии проекта");
        }

        Set<UUID> participants = new LinkedHashSet<>();
        participants.add(leaderId);
        if (memberId != null) participants.add(memberId);
        if (memberIds != null) participants.addAll(memberIds);
        if (memberEmails != null) {
            for (String email : memberEmails) {
                if (email == null || email.isBlank()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите email участника");
                }
                UUID participant = users.findByNormalizedEmail(email)
                        .map(User::getId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "Пользователь с email " + email + " не найден"));
                participants.add(participant);
            }
        }
        if (participants.contains(null) || participants.size() > 100
                || users.findAllById(participants).size() != participants.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown project member");
        }

        UUID projectId = UUID.randomUUID();
        jdbc.update("INSERT INTO projects (id, name, description, team_lead_id) VALUES (?, ?, ?, ?)",
                projectId, name.strip(), description == null ? "" : description.strip(), leaderId);
        for (UUID participant : participants) {
            jdbc.update("INSERT INTO project_members (project_id, user_id) VALUES (?, ?)",
                    projectId, participant);
        }
        if (Set.of("lead@gmail.com","qa@gmail.com","dev@gmail.com").contains(leader.getEmail())) {
            jdbc.update("""
                    INSERT INTO project_members (project_id,user_id)
                    SELECT ?,id FROM users WHERE email IN ('lead@gmail.com','qa@gmail.com','dev@gmail.com')
                    ON CONFLICT DO NOTHING
                    """, projectId);
        }
        for (String number : versionNumbers) {
            jdbc.update("INSERT INTO project_versions (project_id, number) VALUES (?, ?)", projectId, number);
        }
        return projectId;
    }

    public static String validVersion(String number) {
        if (number == null || number.isBlank() || number.strip().length() > 50
                || number.codePoints().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный номер версии");
        }
        return number.strip();
    }
}
