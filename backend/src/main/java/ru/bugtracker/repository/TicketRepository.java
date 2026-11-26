package ru.bugtracker.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ru.bugtracker.entity.Ticket;

public interface TicketRepository extends JpaRepository<Ticket, Ticket.Key>, JpaSpecificationExecutor<Ticket> {
}
