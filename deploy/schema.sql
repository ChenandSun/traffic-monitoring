CREATE TABLE IF NOT EXISTS traffic_warning (
  id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
  source VARCHAR(64) NOT NULL,
  source_event_id VARCHAR(100) COLLATE utf8mb4_bin NOT NULL,
  location VARCHAR(120) NOT NULL,
  occurred_at DATETIME NOT NULL,
  original_plate VARCHAR(20),
  original_confidence DECIMAL(7,6),
  image VARCHAR(72) NOT NULL,
  recognition_status VARCHAR(32) NOT NULL,
  recognized_plate VARCHAR(20),
  recognized_confidence DECIMAL(7,6),
  recognition_error VARCHAR(500),
  task_id CHAR(36) CHARACTER SET ascii,
  review_status VARCHAR(32) NOT NULL,
  verified_plate VARCHAR(20),
  review_reason VARCHAR(250),
  reviewed_by VARCHAR(64),
  reviewed_at DATETIME,
  revision BIGINT NOT NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_warning_source (source, source_event_id),
  KEY ix_warning_time (occurred_at, id),
  KEY ix_warning_review (review_status, occurred_at),
  KEY ix_warning_recognition (recognition_status, occurred_at),
  KEY ix_warning_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS traffic_face_task (
  id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
  origin VARCHAR(16) NOT NULL,
  external_id VARCHAR(100) COLLATE utf8mb4_bin NOT NULL,
  warning_id CHAR(36) CHARACTER SET ascii,
  original_plate VARCHAR(20),
  image VARCHAR(72),
  status VARCHAR(24) NOT NULL,
  plate VARCHAR(20),
  confidence DECIMAL(7,6),
  error VARCHAR(500),
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  UNIQUE KEY uq_face_origin (origin, external_id),
  KEY ix_face_created (created_at, id),
  KEY ix_face_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS traffic_job (
  id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
  kind VARCHAR(16) NOT NULL,
  reference_id CHAR(36) CHARACTER SET ascii NOT NULL,
  payload JSON,
  status VARCHAR(16) NOT NULL,
  attempts INT NOT NULL,
  next_run DATETIME NOT NULL,
  lease_until DATETIME,
  last_error VARCHAR(500),
  KEY ix_job_ready (status, next_run),
  KEY ix_job_lease (status, lease_until),
  KEY ix_job_reference (kind, reference_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS traffic_oidc_account (
  issuer VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
  subject VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
  user_id BIGINT NOT NULL,
  PRIMARY KEY (issuer, subject)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
