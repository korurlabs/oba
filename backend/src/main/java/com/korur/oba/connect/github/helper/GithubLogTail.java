package com.korur.oba.connect.github.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubJobLogPayload;

/**
 * Keeps the last lines of a job log while it streams by. A job log is the run's own output, so its
 * size is the run's choice: only the last lines are held, each line is cut at
 * {@link GithubConstant#JOB_LOG_MAX_LINE_CHARS}, and the read stops after
 * {@link GithubConstant#JOB_LOG_MAX_CHARS}, so memory and time stay bounded however much the run
 * printed. Lines end at "\n"; a "\r" before it is dropped.
 */
public final class GithubLogTail {

    private GithubLogTail() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads a UTF-8 log and keeps its last lines.
     *
     * @param log      the log stream; not closed here
     * @param maxLines how many lines to keep, at least 1
     * @return the kept lines, oldest first, and whether the whole log was read
     * @throws IOException when the stream fails
     */
    public static GithubJobLogPayload read(InputStream log, int maxLines) throws IOException {
        return read(new InputStreamReader(log, StandardCharsets.UTF_8), maxLines, GithubConstant.JOB_LOG_MAX_CHARS);
    }

    /**
     * Reads a log within a character limit and keeps its last lines.
     *
     * @param log      the log
     * @param maxLines how many lines to keep, at least 1
     * @param maxChars how many characters to read at most
     * @return the kept lines, oldest first, and whether the whole log was read
     * @throws IOException when the reader fails
     */
    static GithubJobLogPayload read(Reader log, int maxLines, long maxChars) throws IOException {
        int keep = Math.max(1, maxLines);
        Deque<String> lines = new ArrayDeque<>(keep);
        StringBuilder line = new StringBuilder();
        char[] buffer = new char[GithubConstant.JOB_LOG_READ_BUFFER_CHARS];
        long readChars = 0;
        boolean complete = true;
        int count;
        while ((count = log.read(buffer)) != -1) {
            int usable = (int) Math.min(count, maxChars - readChars);
            for (int index = 0; index < usable; index++) {
                char character = buffer[index];
                if (character == '\n') {
                    keepLine(lines, line, keep);
                } else if (line.length() < GithubConstant.JOB_LOG_MAX_LINE_CHARS) {
                    line.append(character);
                }
            }
            readChars += usable;
            if (usable < count || readChars >= maxChars) {
                complete = usable == count && log.read() == -1;
                break;
            }
        }
        if (!line.isEmpty()) {
            keepLine(lines, line, keep);
        }
        return new GithubJobLogPayload(List.copyOf(lines), complete);
    }

    private static void keepLine(Deque<String> lines, StringBuilder line, int keep) {
        int end = line.length();
        if (end > 0 && line.charAt(end - 1) == '\r') {
            end--;
        }
        if (lines.size() == keep) {
            lines.removeFirst();
        }
        lines.addLast(line.substring(0, end));
        line.setLength(0);
    }
}
