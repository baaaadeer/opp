package ru.bugtracker.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.bugtracker.entity.ProjectMember;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMember.Key> {
}
