-- Login accounts. Adds one table only; nothing is dropped.
USE sassys_creation_db;

CREATE TABLE users (
                       user_id       INT AUTO_INCREMENT PRIMARY KEY,
                       username      VARCHAR(50) NOT NULL UNIQUE,
                       password_hash VARCHAR(64) NOT NULL,
                       password_salt VARCHAR(32) NOT NULL
);