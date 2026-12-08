package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;
import ru.bugtracker.service.UserRegistrationService;

@RestController
@RequestMapping("/api/v1")
public class UserController {

    private final UserRepository users;
    private final ReadAccess access;
    private final UserRegistrationService registration;
    private final BCryptPasswordEncoder passwordEncoder;

    UserController(UserRepository users,
                   ReadAccess access,
                   UserRegistrationService registration,
                   BCryptPasswordEncoder passwordEncoder) {
        this.users = users;
        this.access = access;
        this.registration = registration;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/me")
    public Profile getProfile(HttpServletRequest request) {
        var user = currentUser(request);
        return new Profile(user.getId(), user.getName(), user.getEmail(), user.getRole());
    }

    @PatchMapping("/me")
    public Profile updateProfile(@Valid @RequestBody ProfileUpdate update, HttpServletRequest request) {
        User user = currentUser(request);
        String password = update.password();
        if (password != null && !password.isEmpty()
                && (password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимый пароль");
        }
        String email = update.email().strip().toLowerCase(Locale.ROOT);

        // Allow a user to keep their own reserved email, but prevent taking another's
        registration.checkDemoReservationForProfile(email, user.getId());

        String hash = password == null || password.isEmpty()
                ? user.passwordHash() : passwordEncoder.encode(password);
        user.updateProfile(update.name().strip(), email, hash);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email уже используется");
        }
        return new Profile(user.getId(), user.getName(), user.getEmail(), user.getRole());
    }

    /**
     * Self-registration endpoint — no authentication required.
     * Role whitelist is enforced by {@link UserRegistrationService}.
     */
    @PostMapping("/users")
    public ResponseEntity<Profile> register(@Valid @RequestBody RegistrationRequest body,
                                            HttpServletRequest request) {
        UserRegistrationService.RegistrationInput input =
                new UserRegistrationService.RegistrationInput(
                        body.name(),
                        body.email(),
                        body.password(),
                        body.role()
                );
        User created = registration.create(input);
        request.getSession(true).setAttribute("userId", created.getId());
        Profile profile = new Profile(created.getId(), created.getName(), created.getEmail(), created.getRole());
        return ResponseEntity.status(HttpStatus.CREATED).body(profile);
    }

    @GetMapping("/users")
    public List<UserSummary> findUsers(@RequestParam(defaultValue = "") String search, HttpServletRequest request) {
        if (!currentUser(request).getRole().allows(User.Role.TEAM_LEAD)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return users.findTop20ByNameContainingIgnoreCaseOrderByNameAscIdAsc(search.strip()).stream()
                .map(user -> new UserSummary(user.getId(), user.getName(), user.getRole()))
                .toList();
    }

    private User currentUser(HttpServletRequest request) {
        return users.findById(access.currentUserId(request))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    public record ProfileUpdate(@NotBlank @Size(max = 200) String name,
                                @NotBlank @Email @Size(max = 320) String email,
                                @Size(max = 72) String password) {
    }

    public record RegistrationRequest(@NotBlank @Size(max = 200) String name,
                                      @NotBlank @Email @Size(max = 320) String email,
                                      @NotBlank @Size(min = 12) String password,
                                      String rawRole) {

        public User.Role role() {
            if (rawRole == null || rawRole.isBlank()) {
                return null;
            }
            try {
                return User.Role.valueOf(rawRole.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестная роль: " + rawRole);
            }
        }
    }

    public record Profile(UUID id, String name, String email, User.Role role) {
    }

    public record UserSummary(UUID id, String name, User.Role role) {
    }
}
