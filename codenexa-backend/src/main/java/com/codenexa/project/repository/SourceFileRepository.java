package com.codenexa.project.repository;

import com.codenexa.project.entity.SourceFile;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceFileRepository extends JpaRepository<SourceFile, Long> {

    List<SourceFile> findByVersionIdOrderByRelativePathAsc(Long versionId);
}