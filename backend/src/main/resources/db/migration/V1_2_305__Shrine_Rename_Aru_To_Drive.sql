-- Oba Database Schema - Shrine: Rename Aru To Drive
-- V1_2_305__Shrine_Rename_Aru_To_Drive.sql
--
-- The documents app is now called Drive, so the Java App constant ARU became DRIVE. The constant
-- names are the values of shrine_app_grant_app_enum and shrine_inbox_notification_app_enum, the only
-- enum types that list the apps, so both rename ARU to DRIVE.
--
-- RENAME VALUE keeps the label's position and every stored row: existing grants and inbox
-- notifications of the documents app read as DRIVE without a data update.

ALTER TYPE shrine_app_grant_app_enum RENAME VALUE 'ARU' TO 'DRIVE';

ALTER TYPE shrine_inbox_notification_app_enum RENAME VALUE 'ARU' TO 'DRIVE';
