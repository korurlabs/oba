-- Oba Database Schema - Kaya: Add AGENT Plan Kind And AGENT_RUN Version Source
-- V1_2_161__Kaya_Add_Agent_Plan_Kind_And_Source.sql
--
-- A plan an agent proposes for a ticket is reviewed in Kaya's plan domain like
-- any other plan. plan_plan_kind_enum gets AGENT, the plan of one ticket that
-- its agent runs propose, and plan_plan_version_source_enum gets AGENT_RUN, a
-- version a PLAN run submitted through its run.
-- Alone in its file: a new enum value cannot be used in the transaction that adds it.

ALTER TYPE plan_plan_kind_enum ADD VALUE IF NOT EXISTS 'AGENT';
ALTER TYPE plan_plan_version_source_enum ADD VALUE IF NOT EXISTS 'AGENT_RUN';
