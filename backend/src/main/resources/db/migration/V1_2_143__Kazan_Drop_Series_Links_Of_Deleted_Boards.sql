-- Oba Database Schema - Kazan: Drop Series Links Of Deleted Boards
-- V1_2_143__Kazan_Drop_Series_Links_Of_Deleted_Boards.sql
--
-- Deleting a board soft-deletes it but used to keep its row in
-- kazan.sprint_series_boards. The soft-delete restriction of the board hides it
-- from every read, so loading the boards of such a series failed and the
-- recurrence job could neither roll the series over nor start its next sprint.
-- A board delete now removes the row itself; this removes the rows left behind
-- earlier. The series keeps its live boards, and the job catches up a sprint
-- that ended in the meantime on its next run. A series left without any board
-- is switched off by that run, as it is for any series without boards.
--
-- The positions of the remaining rows keep their gaps: they only give the link
-- order, and a new board is added after the highest one.

-- =====================================================
-- 1. Remove the series rows of soft-deleted boards
-- =====================================================

DELETE FROM kazan.sprint_series_boards ssb
USING kazan.boards b
WHERE b.id = ssb.board_id
  AND b.deleted = TRUE;
