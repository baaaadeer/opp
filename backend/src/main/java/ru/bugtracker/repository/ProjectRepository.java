package ru.bugtracker.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.bugtracker.entity.Project;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    @Query("""
            SELECT p
            FROM Project p
            WHERE EXISTS (
                SELECT 1
                FROM ProjectMember member
                WHERE member.id.projectId = p.id
                  AND member.id.userId = :userId
            )
            ORDER BY p.name, p.id
            """)
    List<Project> findAllByMemberId(@Param("userId") UUID userId);
}
