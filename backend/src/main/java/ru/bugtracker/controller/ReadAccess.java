package ru.bugtracker.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import ru.bugtracker.entity.ProjectMember;
import ru.bugtracker.entity.Ticket;
import ru.bugtracker.repository.ProjectMemberRepository;
import ru.bugtracker.repository.TicketRepository;

@Component
class ReadAccess {

    private final ProjectMemberRepository members;
    private final TicketRepository tickets;

    ReadAccess(ProjectMemberRepository members, TicketRepository tickets) {
        this.members = members;
        this.tickets = tickets;
    }

    UUID currentUserId(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null && session.getAttribute("userId") instanceof UUID userId) {
            return userId;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    void requireMember(UUID userId, UUID projectId) {
        if (!members.existsById(new ProjectMember.Key(projectId, userId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    Ticket requireVisibleTicket(UUID userId, UUID projectId, int number) {
        requireMember(userId, projectId);
        return tickets.findById(new Ticket.Key(projectId, number))
                .filter(ticket -> ticket.getStatus() != Ticket.Status.DRAFT || userId.equals(ticket.getCreatorId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
