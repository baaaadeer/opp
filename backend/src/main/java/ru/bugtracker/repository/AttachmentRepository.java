package ru.bugtracker.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.bugtracker.entity.Attachment;

public interface AttachmentRepository extends JpaRepository<Attachment, Attachment.Key> {
    List<Attachment> findAllByIdProjectIdAndIdTicketNumberOrderByIdNumber(UUID projectId, int ticketNumber);
}
