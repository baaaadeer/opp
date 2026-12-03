package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.UserRepository;

@RestController
@RequestMapping("/api/v1")
public class UserController {

    private final UserRepository users;
    private final ReadAccess access;

    UserController(UserRepository users, ReadAccess access) {
        this.users = users;
        this.access = access;
    }

    @GetMapping("/me")
    public Profile getProfile(HttpServletRequest request) {
        var user = currentUser(request);
        return new Profile(user.getId(), user.getName(), user.getEmail(), user.getRole());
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

    public record Profile(UUID id, String name, String email, User.Role role) {
    }

    public record UserSummary(UUID id, String name, User.Role role) {
    }
}
