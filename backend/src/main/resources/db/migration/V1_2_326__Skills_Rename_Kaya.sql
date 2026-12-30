-- Oba Database Schema - Skills: Rename Kaya To Skills
-- V1_2_326__Skills_Rename_Kaya.sql
--
-- The app that delivers agent configuration is now called Skills, so every database object that
-- carried its former name follows: the schema, the five enum types named after the app, and the
-- stored values that name it. Applied migrations keep the former name; they are history and Flyway
-- validates their checksums.
--
-- All statements are renames. Tables, columns, indexes, constraints and foreign keys move with the
-- schema, and columns, defaults and partial index predicates follow a renamed type by object id, so
-- no row is rewritten and no delete rule or query plan changes.
--
-- Stored values: the Java App constant KAYA became SKILLS and the token kind KAYA_MACHINE became
-- SKILLS_MACHINE. The constant names are the values of shrine_app_grant_app_enum,
-- shrine_inbox_notification_app_enum and apitoken_api_token_kind_enum. RENAME VALUE keeps every
-- stored grant, inbox notification and machine token, which read under the new name.
--
-- The previous application version reads the former names, so the release that carries this
-- migration is a hard cutover.

-- =====================================================
-- 1. Rename the schema
-- =====================================================

ALTER SCHEMA kaya RENAME TO skills;

-- =====================================================
-- 2. Rename the enum types named after the app
-- =====================================================

ALTER TYPE kaya_agent_run_kind_enum RENAME TO skills_agent_run_kind_enum;
ALTER TYPE kaya_agent_run_state_enum RENAME TO skills_agent_run_state_enum;
ALTER TYPE kaya_agent_pull_request_state_enum RENAME TO skills_agent_pull_request_state_enum;
ALTER TYPE kaya_agent_pull_request_ci_state_enum RENAME TO skills_agent_pull_request_ci_state_enum;
ALTER TYPE kaya_duty_status_enum RENAME TO skills_duty_status_enum;

-- =====================================================
-- 3. Rename the stored values that name the app
-- =====================================================

ALTER TYPE shrine_app_grant_app_enum RENAME VALUE 'KAYA' TO 'SKILLS';
ALTER TYPE shrine_inbox_notification_app_enum RENAME VALUE 'KAYA' TO 'SKILLS';
ALTER TYPE apitoken_api_token_kind_enum RENAME VALUE 'KAYA_MACHINE' TO 'SKILLS_MACHINE';
