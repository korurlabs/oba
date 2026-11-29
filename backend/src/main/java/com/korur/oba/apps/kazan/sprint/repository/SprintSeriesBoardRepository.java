package com.korur.oba.apps.kazan.sprint.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.sprint.entity.SprintSeriesBoard;

/**
 * Repository interface for SprintSeriesBoard entity database operations.
 */
@Repository
public interface SprintSeriesBoardRepository extends JpaRepository<SprintSeriesBoard, UUID>,
        JpaSpecificationExecutor<SprintSeriesBoard> {

    /**
     * Lists the boards of a series in link order.
     *
     * @param seriesId ID of the series
     * @return the series' boards by position
     */
    List<SprintSeriesBoard> findBySeries_IdOrderByPositionAsc(UUID seriesId);

    /**
     * Finds the series row of a board; a board belongs to at most one series.
     *
     * @param boardId ID of the board
     * @return the board's series row, empty when the board is in no series
     */
    Optional<SprintSeriesBoard> findByBoard_Id(UUID boardId);

    /**
     * Lists the live boards of a series in link order. The boards are read
     * through a join, so a row whose board is soft-deleted is left out instead
     * of failing the load the way the series' boards collection would: the
     * soft-delete restriction hides that board from a fetch by id.
     *
     * @param seriesId ID of the series
     * @return the series' live boards by position, empty when none is left
     */
    @Query("""
            SELECT b FROM SprintSeriesBoard ssb
            JOIN ssb.board b
            WHERE ssb.series.id = :seriesId
              AND b.deleted = false
            ORDER BY ssb.position, ssb.id
            """)
    List<Board> findLiveBoardsBySeriesId(@Param("seriesId") UUID seriesId);
}
