-- One schema for H2 (MODE=MySQL) and MySQL 8.4. Statements are separated by semicolons.
-- The *_key columns make names unique whatever their case. MySQL collations ignore case anyway; H2 does not.
CREATE TABLE schema_version (version INT NOT NULL PRIMARY KEY);

CREATE TABLE student (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_number VARCHAR(20) NOT NULL,
  student_number_key VARCHAR(20) GENERATED ALWAYS AS (LOWER(student_number)) UNIQUE,
  full_name VARCHAR(200) NOT NULL,
  email VARCHAR(200) NOT NULL,
  email_key VARCHAR(200) GENERATED ALWAYS AS (LOWER(email)) UNIQUE
);

CREATE TABLE app_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(100) NOT NULL,
  username_key VARCHAR(100) GENERATED ALWAYS AS (LOWER(username)) UNIQUE,
  password_hash VARCHAR(200) NOT NULL,
  role VARCHAR(16) NOT NULL CHECK (role IN ('ADMIN', 'INSTRUCTOR', 'STUDENT')),
  student_id BIGINT NULL,
  FOREIGN KEY (student_id) REFERENCES student (id)
);

CREATE TABLE course (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(20) NOT NULL UNIQUE,
  title VARCHAR(200) NOT NULL,
  credits INT NOT NULL CHECK (credits > 0)
);

CREATE TABLE prerequisite (
  course_id BIGINT NOT NULL,
  required_course_id BIGINT NOT NULL,
  min_points DECIMAL(2,1) NOT NULL,
  PRIMARY KEY (course_id, required_course_id),
  FOREIGN KEY (course_id) REFERENCES course (id),
  FOREIGN KEY (required_course_id) REFERENCES course (id)
);

CREATE TABLE term (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(20) NOT NULL UNIQUE,
  starts_on DATE NOT NULL,
  enrolment_open BOOLEAN NOT NULL
);

CREATE TABLE section (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  course_id BIGINT NOT NULL,
  term_id BIGINT NOT NULL,
  -- With the course code this is the section's visible code, such as CS101-02.
  section_no INT NOT NULL CHECK (section_no > 0),
  instructor_id BIGINT NOT NULL,
  capacity INT NOT NULL,
  seats_taken INT NOT NULL DEFAULT 0,
  CHECK (0 <= seats_taken AND seats_taken <= capacity),
  UNIQUE (course_id, term_id, section_no),
  FOREIGN KEY (course_id) REFERENCES course (id),
  FOREIGN KEY (term_id) REFERENCES term (id),
  FOREIGN KEY (instructor_id) REFERENCES app_user (id)
);

CREATE TABLE enrolment (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  section_id BIGINT NOT NULL,
  status VARCHAR(10) NOT NULL CHECK (status IN ('ENROLLED', 'DROPPED')),
  grade VARCHAR(2) NULL,
  UNIQUE (student_id, section_id),
  FOREIGN KEY (student_id) REFERENCES student (id),
  FOREIGN KEY (section_id) REFERENCES section (id)
);

CREATE TABLE audit_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  at_utc DATETIME(6) NOT NULL,
  actor_id BIGINT NULL,
  action VARCHAR(40) NOT NULL,
  entity VARCHAR(40) NOT NULL,
  entity_id BIGINT NULL,
  outcome VARCHAR(20) NOT NULL,
  detail VARCHAR(500) NOT NULL
)
