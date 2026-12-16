package com.codenexa.project.repository;

import com.codenexa.project.entity.ProjectVersion;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectVersionRepository extends JpaRepository<ProjectVersion, Long> {

    List<ProjectVersion> findByProjectIdOrderByVersionNumberDesc(Long projectId);

    List<ProjectVersion> findByProjectIdIn(Collection<Long> projectIds);

    Optional<ProjectVersion> findByProjectIdAndVersionNumber(Long projectId, int versionNumber);

    @Query("select coalesce(max(v.versionNumber), 0) from ProjectVersion v where v.projectId = :projectId")
    Integer findMaxVersionNumber(@Param("projectId") Long projectId);
}