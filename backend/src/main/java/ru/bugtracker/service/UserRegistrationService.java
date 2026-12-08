package ru.bugtracker.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class UserRegistrationService {

    private static final String REGISTRATION_ROLES_QUERY =
            "SELECT role FROM user_registration_roles";

    private final UserRepository users;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;

    UserRegistrationService(UserRepository users,
                            BCryptPasswordEncoder passwordEncoder,
                            JdbcTemplate jdbc) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
    }

    /**
     * Create a new registered user.
     *
     * @param input name, email, plain-text password, desired role
     * @return the persisted User entity (with generated id)
     */
    @Transactional
    public User create(RegistrationInput input) {
        validate(input);

        String normalizedEmail = normalizeEmail(input.email());
        if (emailExists(normalizedEmail)) {
            throw conflict("Адрес уже используется");
        }

        checkDemoReservation(normalizedEmail);

        String hash = passwordEncoder.encode(input.password());

        return users.saveAndFlush(new User(
                input.name().strip(),
                input.role(),
                normalizedEmail,
                hash
        ));
    }

    // ------------------------------------------------------------------
    // Email helpers
    // ------------------------------------------------------------------

    static String normalizeEmail(String raw) {
        return raw.strip().toLowerCase(Locale.ROOT);
    }

    boolean emailExists(String normalizedEmail) {
        List<Long> rows = jdbc.queryForList(
                "SELECT 1 FROM users WHERE lower(btrim(email))=?",
                Long.class, normalizedEmail
        );
        return !rows.isEmpty();
    }

    // ------------------------------------------------------------------
    // Demo-reservation guard
    // ------------------------------------------------------------------

    void checkDemoReservation(String normalizedEmail) {
        List<String> reserved = jdbc.queryForList(
                "SELECT LOWER(BTRIM(email)) FROM users",
                String.class
        );

        for (String r : reserved) {
            if (r.equals(normalizedEmail)) {
                throw conflict("Этот адрес зарезервирован для демо-аккаунта");
            }
        }
    }

    // Also used by PATCH /me – allows current user to keep their own demo address
    boolean canTakeReservedAddress(String normalizedEmail, UUID currentUserId) {
        if (currentUserId == null) {
            return false;
        }
        List<Object[]> rows = jdbc.queryForList(
                "SELECT id, LOWER(BTRIM(email)) FROM users",
                Object[].class
        );

        for (Object[] row : rows) {
            String emailLower = ((String) row[1]).toLowerCase(Locale.ROOT);
            if (emailLower.equals(normalizedEmail)) {
                UUID userId = ((UUID) row[0]);
                if (userId.equals(currentUserId)) {
                    return true; // user is changing their own demo address back or keeping it
                }
                // someone else owns this reserved email
                throw conflict("Этот адрес зарезервирован для демо-аккаунта");
            }
        }
        return true;
    }

    public void checkDemoReservationForProfile(String normalizedEmail, UUID currentUserId) {
        if (currentUserId == null) {
            return;
        }
        List<Object[]> rows = jdbc.queryForList(
                "SELECT id, LOWER(BTRIM(email)) FROM users",
                Object[].class
        );

        for (Object[] row : rows) {
            String emailLower = ((String) row[1]).toLowerCase(Locale.ROOT);
            if (emailLower.equals(normalizedEmail)) {
                UUID ownerId = ((UUID) row[0]);
                if (!ownerId.equals(currentUserId)) {
                    throw conflict("Этот адрес зарезервирован для демо-аккаунта");
                }
                return;
            }
        }
    }

    // ------------------------------------------------------------------
    // Validation
    // ------------------------------------------------------------------

    private void validate(RegistrationInput input) {
        // name
        String name = input.name();
        if (name == null || name.isBlank()) {
            throw badRequest("Укажите имя");
        }
        String trimmed = name.strip();
        int len = trimmed.length();
        if (len < 1 || len > 200) {
            throw badRequest("Имя должно быть от 1 до 200 символов");
        }

        // email
        String email = input.email();
        if (email == null || email.isBlank()) {
            throw badRequest("Укажите адрес электронной почты");
        }
        String normed = normalizeEmail(email);
        if (normed.length() > 320) {
            throw badRequest("Длина адреса не должна превышать 320 символов");
        }
        if (!isValidEmail(normed)) {
            throw badRequest("Некорректный формат адреса электронной почты");
        }

        // password
        String password = input.password();
        if (password == null || password.isBlank()) {
            throw badRequest("Пароль должен быть указан");
        }
        byte[] bytes = password.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 12) {
            throw badRequest("Минимальная длина пароля — 12 символов");
        }
        if (bytes.length > 72) {
            throw badRequest("Максимальная длина пароля — 72 байт в кодировке UTF-8");
        }

        // role
        User.Role role = input.role();
        if (role == null) {
            throw badRequest("Выберите роль");
        }
        List<String> allowedRoles = getAllowedRegistrationRoles();
        if (!allowedRoles.contains(role.name())) {
            throw badRequest("Роль '" + role.name() + "' недоступна для самостоятельной регистрации");
        }
    }

    private boolean isValidEmail(String email) {
        // Basic RFC 5322-inspired pattern suitable for validation
        return email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$");
    }

    // ------------------------------------------------------------------
    // Role whitelist (reads from DB when possible, falls back to defaults)
    // ------------------------------------------------------------------

    private volatile List<String> cachedRoles = null;

    private List<String> getAllowedRegistrationRoles() {
        List<String> roles = cachedRoles;
        if (roles != null) {
            return roles;
        }
        synchronized (this) {
            roles = cachedRoles;
            if (roles != null) {
                return roles;
            }
            try {
                roles = jdbc.queryForList(REGISTRATION_ROLES_QUERY, String.class);
            } catch (Exception e) {
                // Table doesn't exist yet (pre-migration) – fall back to built-in defaults
                roles = List.of("TESTER", "DEVELOPER");
            }
            cachedRoles = roles;
        }
        return roles;
    }

    // ------------------------------------------------------------------
    // HTTP status helpers
    // ------------------------------------------------------------------

    private ResponseStatusException badRequest(String msg) {
        return new ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, msg
        );
    }

    private ResponseStatusException conflict(String msg) {
        throw new ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, msg
        );
    }

    // ------------------------------------------------------------------
    // DTO
    // ------------------------------------------------------------------

    public record RegistrationInput(
            String name,
            String email,
            String password,
            User.Role role
    ) {}
}
