package com.korur.oba.connect.github.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubJobLogPayload;

class GithubLogTailUnitTest {

    private static String numberedLines(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(index -> "line " + index)
                .collect(Collectors.joining("\n", "", "\n"));
    }

    @Test
    void read_fewerLinesThanKept_returnsAllLinesAndComplete() throws IOException {
        // Act
        GithubJobLogPayload log = GithubLogTail.read(new StringReader("one\ntwo\nthree\n"), 5, 1_000);

        // Assert
        assertThat(log.lines()).containsExactly("one", "two", "three");
        assertThat(log.complete()).isTrue();
    }

    @Test
    void read_moreLinesThanKept_returnsTheLastLinesOldestFirst() throws IOException {
        GithubJobLogPayload log = GithubLogTail.read(new StringReader(numberedLines(500)), 200, 1_000_000);

        assertThat(log.lines()).hasSize(200);
        assertThat(log.lines().getFirst()).isEqualTo("line 301");
        assertThat(log.lines().getLast()).isEqualTo("line 500");
        assertThat(log.complete()).isTrue();
    }

    @Test
    void read_windowsLineEndingsAndLastLineWithoutNewline_dropsCarriageReturnAndKeepsLastLine() throws IOException {
        GithubJobLogPayload log = GithubLogTail.read(new StringReader("one\r\ntwo\r\n\r\nlast"), 10, 1_000);

        assertThat(log.lines()).containsExactly("one", "two", "", "last");
    }

    @Test
    void read_lineLongerThanTheLimit_isCut() throws IOException {
        String longLine = "x".repeat(GithubConstant.JOB_LOG_MAX_LINE_CHARS + 500);

        GithubJobLogPayload log = GithubLogTail.read(new StringReader(longLine + "\nshort\n"), 10, 1_000_000);

        assertThat(log.lines()).hasSize(2);
        assertThat(log.lines().getFirst()).hasSize(GithubConstant.JOB_LOG_MAX_LINE_CHARS);
        assertThat(log.lines().getLast()).isEqualTo("short");
        assertThat(log.complete()).isTrue();
    }

    @Test
    void read_logLongerThanTheCharacterLimit_stopsThereAndIsIncomplete() throws IOException {
        // "aaaa\nbbbb\ncccc\n" read up to 12 characters ends inside "cccc".
        GithubJobLogPayload log = GithubLogTail.read(new StringReader("aaaa\nbbbb\ncccc\ndddd\n"), 10, 12);

        assertThat(log.lines()).containsExactly("aaaa", "bbbb", "cc");
        assertThat(log.complete()).isFalse();
    }

    @Test
    void read_logExactlyAtTheCharacterLimit_isComplete() throws IOException {
        GithubJobLogPayload log = GithubLogTail.read(new StringReader("aaaa\nbbbb\n"), 10, 10);

        assertThat(log.lines()).containsExactly("aaaa", "bbbb");
        assertThat(log.complete()).isTrue();
    }

    @Test
    void read_logLongerThanOneBuffer_keepsLinesAcrossBufferEdges() throws IOException {
        String log = numberedLines(5_000);

        GithubJobLogPayload result = GithubLogTail.read(new StringReader(log), 3, 1_000_000);

        assertThat(log.length()).isGreaterThan(GithubConstant.JOB_LOG_READ_BUFFER_CHARS);
        assertThat(result.lines()).containsExactly("line 4998", "line 4999", "line 5000");
        assertThat(result.complete()).isTrue();
    }

    @Test
    void read_noLinesWanted_stillKeepsTheLastLine() throws IOException {
        GithubJobLogPayload log = GithubLogTail.read(new StringReader("one\ntwo\n"), 0, 1_000);

        assertThat(log.lines()).containsExactly("two");
    }

    @Test
    void read_emptyLog_returnsNoLinesAndComplete() throws IOException {
        GithubJobLogPayload log = GithubLogTail.read(new StringReader(""), 200, 1_000);

        assertThat(log.lines()).isEmpty();
        assertThat(log.complete()).isTrue();
    }

    @Test
    void read_utf8Stream_decodesMultiByteCharacters() throws IOException {
        byte[] bytes = "2026-11-29T09:00:00Z ✓ geçti\n2026-11-29T09:00:01Z ✗ başarısız\n"
                .getBytes(StandardCharsets.UTF_8);

        GithubJobLogPayload log = GithubLogTail.read(new ByteArrayInputStream(bytes), 200);

        assertThat(log.lines()).isEqualTo(List.of("2026-11-29T09:00:00Z ✓ geçti", "2026-11-29T09:00:01Z ✗ başarısız"));
        assertThat(log.complete()).isTrue();
    }
}
