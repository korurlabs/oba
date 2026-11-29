package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The end of a job's log. The log is the run's own output, so it is read within bounds: a line longer
 * than the line limit is cut, and a log longer than the read limit is read up to there.
 *
 * @param lines    the last lines read, oldest first, without line endings
 * @param complete false when the read stopped at the limit, so the lines are not the end of the log
 */
public record GithubJobLogPayload(
        List<String> lines,
        boolean complete
) {
}
