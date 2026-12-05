-- Forgot password: one security question per user. Adds columns only; nothing is dropped.
USE sassys_creation_db;

ALTER TABLE users
    ADD security_question VARCHAR(100) NULL,
    ADD answer_hash       VARCHAR(64)  NULL,
    ADD answer_salt       VARCHAR(32)  NULL;
