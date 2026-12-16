package com.codenexa.project.repository;

import com.codenexa.project.entity.Project;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findByUserIdOrderByUpdatedAtDesc(Long userId);

    /** Every project lookup includes the owner, so other users' projects simply do not exist. */
    Optional<Project> findByIdAndUserId(Long id, Long userId);

    boolean existsByUserIdAndName(Long userId, String name);

    boolean existsByUserIdAndNameAndIdNot(Long userId, String name, Long id);

    /** Locks the row so two simultaneous uploads cannot receive the same version number. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.userId = :userId")
    Optional<Project> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);
}