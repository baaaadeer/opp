package ru.bugtracker.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Locale;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.bugtracker.entity.User;

public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("""
            SELECT u
            FROM User u
            WHERE EXISTS (
                SELECT 1
                FROM ProjectMember member
                WHERE member.id.projectId = :projectId AND member.id.userId = u.id
            )
            ORDER BY u.name, u.id
            """)
    List<User> findAllByProjectId(@Param("projectId") UUID projectId);
    Optional<User> findByEmail(String email);
    default Optional<User> findByNormalizedEmail(String email) {
        return findByEmail(email.strip().toLowerCase(Locale.ROOT));
    }
    List<User> findTop20ByNameContainingIgnoreCaseOrderByNameAscIdAsc(String name);
}
