-- CodeNexa - 04_code_intelligence_tables.sql
-- Run in MySQL Workbench. Creates new tables only; existing tables are not altered.
-- Assumes projects.id, project_versions.id and source_files.id are signed BIGINT.

USE codenexa_db;

-- One analysis of one immutable project version
CREATE TABLE IF NOT EXISTS analysis_runs (
    id                      BIGINT NOT NULL AUTO_INCREMENT,
    project_id              BIGINT NOT NULL,
    version_id              BIGINT NOT NULL,
    status                  VARCHAR(30) NOT NULL DEFAULT 'QUEUED',
    error_message           VARCHAR(2000) NULL,
    files_analyzed          INT NOT NULL DEFAULT 0,
    lines_of_code           INT NOT NULL DEFAULT 0,
    total_issues            INT NOT NULL DEFAULT 0,
    critical_count          INT NOT NULL DEFAULT 0,
    high_count              INT NOT NULL DEFAULT 0,
    medium_count            INT NOT NULL DEFAULT 0,
    low_count               INT NOT NULL DEFAULT 0,
    duplicated_lines        INT NOT NULL DEFAULT 0,
    duplication_percentage  DECIMAL(5,2) NULL,
    average_complexity      DECIMAL(8,2) NULL,
    max_complexity          INT NULL,
    debt_minutes            INT NULL,
    debt_ratio              DECIMAL(10,2) NULL,
    maintainability_rating  CHAR(1) NULL,
    quality_score           DECIMAL(5,2) NULL,
    created_at              DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    started_at              DATETIME(6) NULL,
    completed_at            DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_runs_project_created (project_id, created_at),
    KEY idx_runs_version (version_id),
    CONSTRAINT fk_runs_project FOREIGN KEY (project_id)
        REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_runs_version FOREIGN KEY (version_id)
        REFERENCES project_versions (id) ON DELETE CASCADE,
    CONSTRAINT chk_runs_status CHECK (status IN
        ('QUEUED','RUNNING','COMPLETED','COMPLETED_WITH_ERRORS','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Outcome of each analyzer within a run (PMD, CPD; later CHECKSTYLE, ESLINT)
CREATE TABLE IF NOT EXISTS analysis_tool_runs (
    id             BIGINT NOT NULL AUTO_INCREMENT,
    run_id         BIGINT NOT NULL,
    tool           VARCHAR(30) NOT NULL,
    tool_version   VARCHAR(30) NULL,
    status         VARCHAR(30) NOT NULL,
    exit_code      INT NULL,
    duration_ms    BIGINT NULL,
    finding_count  INT NOT NULL DEFAULT 0,
    error_message  VARCHAR(2000) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tool_per_run (run_id, tool),
    CONSTRAINT fk_tool_runs_run FOREIGN KEY (run_id)
        REFERENCES analysis_runs (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Normalized findings from all tools
CREATE TABLE IF NOT EXISTS analysis_issues (
    id                   BIGINT NOT NULL AUTO_INCREMENT,
    run_id               BIGINT NOT NULL,
    source_file_id       BIGINT NULL,
    file_path            VARCHAR(1000) NOT NULL,
    tool                 VARCHAR(30) NOT NULL,
    rule_key             VARCHAR(200) NOT NULL,
    category             VARCHAR(30) NOT NULL,
    severity             VARCHAR(20) NOT NULL,
    message              VARCHAR(2000) NOT NULL,
    start_line           INT NOT NULL,
    end_line             INT NOT NULL,
    start_column         INT NULL,
    end_column           INT NULL,
    code_snippet         TEXT NULL,
    remediation_minutes  INT NOT NULL DEFAULT 0,
    fingerprint          CHAR(64) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_issues_run_severity (run_id, severity),
    KEY idx_issues_run_category (run_id, category),
    KEY idx_issues_run_file (run_id, source_file_id),
    KEY idx_issues_run_fingerprint (run_id, fingerprint),
    CONSTRAINT fk_issues_run FOREIGN KEY (run_id)
        REFERENCES analysis_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_issues_file FOREIGN KEY (source_file_id)
        REFERENCES source_files (id) ON DELETE CASCADE,
    CONSTRAINT chk_issues_severity CHECK (severity IN
        ('CRITICAL','HIGH','MEDIUM','LOW')),
    CONSTRAINT chk_issues_category CHECK (category IN
        ('BUG','CODE_SMELL','COMPLEXITY','UNUSED_CODE','DUPLICATION','CODING_STANDARD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Per-file metrics
CREATE TABLE IF NOT EXISTS analysis_file_metrics (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    run_id            BIGINT NOT NULL,
    source_file_id    BIGINT NULL,
    file_path         VARCHAR(1000) NOT NULL,
    lines_of_code     INT NOT NULL DEFAULT 0,
    issue_count       INT NOT NULL DEFAULT 0,
    duplicated_lines  INT NOT NULL DEFAULT 0,
    max_complexity    INT NULL,
    debt_minutes      INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_metric_per_file (run_id, source_file_id),
    CONSTRAINT fk_metrics_run FOREIGN KEY (run_id)
        REFERENCES analysis_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_metrics_file FOREIGN KEY (source_file_id)
        REFERENCES source_files (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One CPD duplicate block
CREATE TABLE IF NOT EXISTS analysis_duplications (
    id           BIGINT NOT NULL AUTO_INCREMENT,
    run_id       BIGINT NOT NULL,
    line_count   INT NOT NULL,
    token_count  INT NOT NULL,
    fragment     MEDIUMTEXT NULL,
    PRIMARY KEY (id),
    KEY idx_dup_run (run_id),
    CONSTRAINT fk_dup_run FOREIGN KEY (run_id)
        REFERENCES analysis_runs (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Every location where a duplicate block appears
CREATE TABLE IF NOT EXISTS analysis_duplication_occurrences (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    duplication_id  BIGINT NOT NULL,
    source_file_id  BIGINT NULL,
    file_path       VARCHAR(1000) NOT NULL,
    start_line      INT NOT NULL,
    end_line        INT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_occurrence_dup (duplication_id),
    CONSTRAINT fk_occurrence_dup FOREIGN KEY (duplication_id)
        REFERENCES analysis_duplications (id) ON DELETE CASCADE,
    CONSTRAINT fk_occurrence_file FOREIGN KEY (source_file_id)
        REFERENCES source_files (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

SHOW TABLES LIKE 'analysis%';