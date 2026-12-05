package ru.bugtracker.controller;

import static java.util.stream.Collectors.toMap;

import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.ProjectMember;
import ru.bugtracker.entity.Ticket;
import ru.bugtracker.entity.User;
import ru.bugtracker.repository.ProjectRepository;
import ru.bugtracker.repository.TicketRepository;
import ru.bugtracker.repository.UserRepository;

@RestController
@RequestMapping("/api/v1")
public class TicketController {

    private final TicketRepository tickets;
    private final ProjectRepository projects;
    private final UserRepository users;
    private final ReadAccess access;

    TicketController(TicketRepository tickets, ProjectRepository projects, UserRepository users, ReadAccess access) {
        this.tickets = tickets;
        this.projects = projects;
        this.users = users;
        this.access = access;
    }

    @GetMapping("/tickets")
    public TicketPage listTickets(
            @RequestParam(defaultValue = "all") String scope,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) Ticket.Status status,
            @RequestParam(required = false) Ticket.Priority priority,
            @RequestParam(required = false) UUID assigneeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        var userId = access.currentUserId(request);
        var ticketScope = TicketScope.parse(scope);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size");
        }
        var sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id.projectId"), Sort.Order.asc("id.number"));
        var result = tickets.findAll(
                matchingTickets(userId, ticketScope == TicketScope.DRAFTS && access.canManageDrafts(userId),
                        ticketScope, normalizeSearch(search), projectId,
                        status, priority, assigneeId),
                PageRequest.of(page, size, sort)
        );
        var projectIds = result.stream().map(ticket -> ticket.getId().projectId()).distinct().toList();
        var assigneeIds = result.stream().map(Ticket::getAssigneeId).filter(Objects::nonNull).distinct().toList();
        var projectNames = projects.findAllById(projectIds).stream()
                .collect(toMap(project -> project.getId(), project -> project.getName()));
        var assignees = users.findAllById(assigneeIds).stream()
                .collect(toMap(User::getId, user -> user));
        var items = result.stream().map(ticket -> new TicketListItem(
                ticket.getId().projectId(), ticket.getId().number(), ticket.getTitle(), ticket.getStatus(),
                ticket.getPriority(), projectNames.get(ticket.getId().projectId()), ticket.getVersionNumber(),
                ticket.getAssigneeId(),
                assignees.containsKey(ticket.getAssigneeId()) ? assignees.get(ticket.getAssigneeId()).getName() : null,
                ticket.getDeadline(),
                assignees.containsKey(ticket.getAssigneeId()) ? assignees.get(ticket.getAssigneeId()).getRole() : null
        )).toList();
        return new TicketPage(items, page, size, result.getTotalElements());
    }

    @GetMapping("/tickets/counts")
    public Map<String, Long> counts(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) Ticket.Status status,
            @RequestParam(required = false) Ticket.Priority priority,
            @RequestParam(required = false) UUID assigneeId,
            HttpServletRequest request) {
        UUID userId = access.currentUserId(request);
        boolean managesDrafts = access.canManageDrafts(userId);
        Map<String, Long> counts = new LinkedHashMap<>();
        for (TicketScope scope : TicketScope.values()) {
            counts.put(scope.key, tickets.count(matchingTickets(userId,
                    scope == TicketScope.DRAFTS && managesDrafts, scope, normalizeSearch(search),
                    projectId, status, priority, assigneeId)));
        }
        return counts;
    }

    private static String normalizeSearch(String search) {
        return search.strip().toLowerCase(Locale.ROOT);
    }

    @GetMapping("/projects/{projectId}/tickets/{ticketNumber}")
    public TicketDetails getTicket(
            @PathVariable UUID projectId, @PathVariable int ticketNumber, HttpServletRequest request
    ) {
        var ticket = access.requireVisibleTicket(access.currentUserId(request), projectId, ticketNumber);
        return new TicketDetails(
                projectId, ticketNumber, ticket.getTitle(), ticket.getDescription(), ticket.getStepsToReproduce(),
                ticket.getStatus(), ticket.getPriority(), ticket.getCreatorId(), ticket.getAssigneeId(),
                ticket.getVersionNumber(), ticket.getCreatedAt(), ticket.getDeadline(), ticket.getPlanningReason(),
                ticket.getReassignmentReason(), ticket.getClosedAt()
        );
    }

    private Specification<Ticket> matchingTickets(
            UUID userId, boolean canManageDrafts, TicketScope scope, String search, UUID projectId,
            Ticket.Status status, Ticket.Priority priority, UUID assigneeId
    ) {
        return (ticket, query, cb) -> {
            var key = ticket.get("id");
            var membership = query.subquery(Integer.class);
            var member = membership.from(ProjectMember.class).get("id");
            membership.select(cb.literal(1)).where(
                    cb.equal(member.get("projectId"), key.get("projectId")),
                    cb.equal(member.get("userId"), userId)
            );

            var filters = new ArrayList<Predicate>();
            filters.add(cb.exists(membership));
            if (scope == TicketScope.DRAFTS) {
                filters.add(cb.equal(ticket.get("status"), Ticket.Status.DRAFT));
            } else {
                filters.add(cb.notEqual(ticket.get("status"), Ticket.Status.DRAFT));
            }
            if ((scope == TicketScope.DRAFTS && !canManageDrafts) || scope == TicketScope.CREATED_BY_ME) {
                filters.add(cb.equal(ticket.get("creatorId"), userId));
            }
            if (scope == TicketScope.ASSIGNED_TO_ME) {
                filters.add(cb.equal(ticket.get("assigneeId"), userId));
            }
            if (scope == TicketScope.UNASSIGNED) {
                filters.add(cb.isNull(ticket.get("assigneeId")));
            }
            if (scope == TicketScope.ACTIVE || scope == TicketScope.UNASSIGNED || scope == TicketScope.OVERDUE) {
                filters.add(cb.notEqual(ticket.get("status"), Ticket.Status.CLOSED));
            }
            if (scope == TicketScope.OVERDUE) {
                filters.add(cb.lessThan(ticket.<Instant>get("deadline"), Instant.now()));
            }
            if (projectId != null) {
                filters.add(cb.equal(key.get("projectId"), projectId));
            }
            if (status != null) {
                filters.add(cb.equal(ticket.get("status"), status));
            }
            if (priority != null) {
                filters.add(cb.equal(ticket.get("priority"), priority));
            }
            if (assigneeId != null) {
                filters.add(cb.equal(ticket.get("assigneeId"), assigneeId));
            }
            if (!search.isEmpty()) {
                filters.add(cb.or(
                        cb.gt(cb.locate(cb.lower(ticket.get("title")), search), 0),
                        cb.gt(cb.locate(cb.concat("bt-", key.get("number").cast(String.class)), search), 0)
                ));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
    }

    private enum TicketScope {
        ALL("all"), CREATED_BY_ME("createdByMe"), ASSIGNED_TO_ME("assignedToMe"),
        DRAFTS("drafts"), ACTIVE("active"), UNASSIGNED("unassigned"), OVERDUE("overdue");

        final String key;

        TicketScope(String key) {
            this.key = key;
        }

        static TicketScope parse(String value) {
            for (TicketScope scope : values()) {
                if (scope.key.equals(value)) return scope;
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown ticket scope");
        }
    }

    public record TicketPage(List<TicketListItem> items, int page, int size, long total) {
    }

    public record TicketListItem(
            UUID projectId, int number, String title, Ticket.Status status, Ticket.Priority priority,
            String projectName, String versionNumber, UUID assigneeId, String assigneeName, Instant deadline, User.Role assigneeRole
    ) {
    }

    public record TicketDetails(
            UUID projectId, int number, String title, String description, String stepsToReproduce,
            Ticket.Status status, Ticket.Priority priority, UUID creatorId, UUID assigneeId, String versionNumber,
            Instant createdAt, Instant deadline, String planningReason, String reassignmentReason, Instant closedAt
    ) {
    }
}
