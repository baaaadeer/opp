package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.repository.UserRepository;

@RestController
@RequestMapping("/api/v1/session")
public class SessionController {

    private final UserRepository users;
    private final BCryptPasswordEncoder passwords;

    public SessionController(UserRepository users, BCryptPasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void login(@Valid @RequestBody Credentials credentials,
                      HttpServletRequest request) {
        if (credentials.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        String email = credentials.email().toLowerCase(Locale.ROOT);
        var user = users.findByEmail(email)
                .filter(account -> passwords.matches(
                        credentials.password(), account.passwordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED));

        var previousSession = request.getSession(false);
        if (previousSession != null) {
            previousSession.invalidate();
        }

        request.getSession(true).setAttribute("userId", user.getId());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    public record Credentials(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(max = 72) String password) {
    }
}