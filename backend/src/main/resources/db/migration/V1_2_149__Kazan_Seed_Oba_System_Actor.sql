-- Oba Database Schema - Kazan: Seed The Oba System Actor
-- V1_2_149__Kazan_Seed_Oba_System_Actor.sql
--
-- Creates the one OBA system actor, the creator of the incident tickets oba
-- raises itself. Each system actor type has exactly one row
-- (system_actors_type_uk), so a rerun changes nothing.

INSERT INTO kazan.system_actors (id, name, type)
VALUES (gen_random_uuid(), 'Oba', 'OBA')
ON CONFLICT (type) DO NOTHING;
