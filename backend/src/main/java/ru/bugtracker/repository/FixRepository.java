package ru.bugtracker.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.bugtracker.entity.Fix;

public interface FixRepository extends JpaRepository<Fix, Fix.Key> {
    List<Fix> findAllByIdProjectIdAndIdTicketNumberOrderByIdNumber(UUID projectId, int ticketNumber);
}
