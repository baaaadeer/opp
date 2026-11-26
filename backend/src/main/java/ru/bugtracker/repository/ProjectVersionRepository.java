package ru.bugtracker.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.bugtracker.entity.ProjectVersion;

public interface ProjectVersionRepository extends JpaRepository<ProjectVersion, ProjectVersion.Key> {
    List<ProjectVersion> findAllByIdProjectIdOrderByIdNumber(UUID projectId);
}
