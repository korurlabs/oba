package com.korur.oba.dojo.architecture;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Guards the rule that the backend writes every method as plain steps: no stream, no ternary, no
 * Map helper or Optional and collection callback that takes a function. A junior reads a loop and
 * an if/else at once; a chain of lambdas hides the order of the steps and where a value comes from.
 *
 * The scan itself lives in {@link ExplicitJavaScanner}. This class holds the two exceptions and
 * checks the real source trees with them.
 */
class ExplicitJavaUnitTest {

    private static final Path MAIN_ROOT = Paths.get("src/main/java/com/korur/oba");
    private static final Path TEST_ROOT = Paths.get("src/test/java/com/korur/oba");
    private static final Path PENDING_MARKERS = Paths.get("src/test/resources/explicit-java/pending");

    /**
     * The compute calls that stay: each updates a ConcurrentHashMap atomically per key, and that
     * atomicity is what stops two threads from both taking the last slot of a rate limit, a permit
     * or a session. A plain get and put there would be a race. The list is to be emptied once these
     * calls have an explicit, still atomic form; until then it may only shrink. Each entry names the
     * file under the root package and the call as written, with the number of such calls the file
     * holds; a call more or less than listed fails.
     */
    private static final Map<String, Integer> KEPT_COMPUTE_CALLS = Map.ofEntries(
            Map.entry("apps/kaya/ingest/helper/IngestRateLimiter.java|windows.compute(", 1),
            Map.entry("apps/kaya/lesson/helper/LessonDeliveryBulkhead.java|permits.compute(", 1),
            Map.entry("apps/kaya/lesson/helper/LessonDeliveryBulkhead.java|permits.computeIfPresent(", 1),
            Map.entry("apps/kaya/lesson/helper/LessonDeliveryRateLimiter.java|windows.compute(", 1),
            Map.entry("apps/kaya/session/service/impl/SessionLiveServiceImpl.java|emittersByOrganization.computeIfAbsent(", 1),
            Map.entry("apps/kaya/session/service/impl/SessionLiveServiceImpl.java|emittersByOrganization.computeIfPresent(", 1),
            Map.entry("apps/kazan/chat/helper/ChatSendRateLimiter.java|sendTimesByUser.compute(", 1),
            Map.entry("connect/realtime/service/RealtimeSessionRegistry.java|sessions.computeIfPresent(", 2),
            Map.entry("connect/realtime/service/RealtimeSessionRegistry.java|tracked.sendWindows().compute(", 1),
            Map.entry("dojo/logging/enums/LogPrefix.java|CACHE.computeIfAbsent(", 1),
            Map.entry("dojo/security/token/helper/ApiTokenRateLimiter.java|windows.compute(", 1));

    @Test
    @DisplayName("The main and test code holds no stream, ternary or function-taking helper outside the two exceptions")
    void backendSources_holdNoImplicitConstructOutsideTheExceptions() throws IOException {
        // Arrange: the build runs in backend, where both source trees exist.
        assertThat(MAIN_ROOT).isDirectory();
        assertThat(TEST_ROOT).isDirectory();

        // Act: scan both trees with the kept calls and the pending markers.
        List<String> violations = ExplicitJavaScanner.findViolations(MAIN_ROOT, TEST_ROOT, PENDING_MARKERS, KEPT_COMPUTE_CALLS);

        // Assert: nothing is found; each finding names its file and line.
        assertThat(violations)
                .as("Write these as for loops, if/else and get/put (CONTRIBUTING.md, Java code style)")
                .isEmpty();
    }

    @Nested
    @DisplayName("Scanning source trees for implicit constructs")
    class FindViolations {

        @TempDir
        private Path directory;

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.dojo.architecture.ExplicitJavaUnitTest#offendingLines")
        @DisplayName("Each implicit construct is reported with its file and line")
        void offendingLine_isReportedWithItsFileAndLine(String construct, String offendingLine) throws IOException {
            // Arrange
            // A main class holds the construct on its third line.
            Path offender = aMainClass("Offender.java", "package x;", "class Offender {", offendingLine, "}");

            // Act: the trees are scanned.
            List<String> violations = scan(Map.of());

            // Assert: exactly that line is reported, under the construct's name.
            assertThat(violations).containsExactly(offender + ":3: " + construct);
        }

        @Test
        @DisplayName("Wildcards, words in literals and comments, and calls without a function are not reported")
        void lookAlikes_areNotReported() throws IOException {
            // Arrange
            // A main class holds only text that looks like a construct.
            aMainClass("Clean.java",
                    "package x;",
                    "/** Never call .stream() or Collectors.toList() here. */",
                    "class Clean {",
                    "    Class<?> type;",
                    "    java.util.Map<String, ? extends Number> numbers;",
                    "    java.util.List<? super Integer> sink;",
                    "    String text = \"a ? b : c .stream()\";",
                    "    char mark = '?';",
                    "    String block = \"\"\"",
                    "        x ? y : z, list.forEach(item -> item)",
                    "        \"\"\";",
                    "    String plain = text.replaceAll(\"a\", \"b\"); // a ? b",
                    "    void each(java.util.function.Consumer<String> action) { java.util.List.of(text).forEach(action); }",
                    "}");

            // Act: the trees are scanned.
            List<String> violations = scan(Map.of());

            // Assert: nothing is reported.
            assertThat(violations).isEmpty();
        }

        @Test
        @DisplayName("A kept compute call passes, and one more such call in the same file fails")
        void keptComputeCall_passesAndAnExtraOneFails() throws IOException {
            // Arrange
            // A rate limiter holds its listed compute call.
            aMainClass("Limiter.java", "package x;", "class Limiter {", "    void take() { windows.compute(key, (k, v) -> v); }", "}");
            // A second class holds the same call, which is not listed for it.
            Path other = aMainClass("Other.java", "package x;", "class Other {", "    void take() { windows.compute(key, (k, v) -> v); }", "}");

            // Act: the trees are scanned with the limiter's call kept.
            List<String> violations = scan(Map.of("Limiter.java|windows.compute(", 1));

            // Assert: only the unlisted call is reported.
            assertThat(violations).containsExactly(other + ":3: windows.compute( is not a kept compute call");
        }

        @Test
        @DisplayName("A kept compute call fails when its file holds more or fewer such calls than listed")
        void keptComputeCount_differentFromTheList_fails() throws IOException {
            // Arrange
            // The limiter holds two listed calls, but the list allows one; a second listed file holds none.
            aMainClass("Limiter.java", "package x;", "class Limiter {",
                    "    void take() { windows.compute(key, (k, v) -> v); windows.compute(key, (k, v) -> v); }", "}");
            aMainClass("Gone.java", "package x;", "class Gone { }");

            // Act: the trees are scanned with both calls kept once.
            List<String> violations = scan(Map.of("Limiter.java|windows.compute(", 1, "Gone.java|permits.compute(", 1));

            // Assert: both differences are reported.
            assertThat(violations).containsExactly(
                    "Gone.java|permits.compute(: found 0 such calls, the kept list allows 1",
                    "Limiter.java|windows.compute(: found 2 such calls, the kept list allows 1");
        }

        @Test
        @DisplayName("A file under a pending marker is skipped in both trees until the marker is deleted")
        void fileUnderAPendingPrefix_isSkipped() throws IOException {
            // Arrange
            // The chat package still waits to be rewritten, in main and in test code.
            aMainClass("chat/Lister.java", "package x;", "class Lister { int size = list.stream().toList().size(); }");
            aTestClass("chat/ListerUnitTest.java", "package x;", "class ListerUnitTest { int size = ok ? 1 : 0; }");
            aMarker("kazan-chat.txt", "chat/");

            // Act: the trees are scanned.
            List<String> violations = scan(Map.of());

            // Assert: nothing is reported.
            assertThat(violations).isEmpty();
        }

        @Test
        @DisplayName("A pending prefix inside another marker's prefix fails, so the inner package is checked once its marker goes")
        void nestedPendingPrefixes_fail() throws IOException {
            // Arrange
            // Two markers, one naming a package inside the other's.
            aMainClass("chat/service/Lister.java", "package x;", "class Lister { }");
            Path outer = aMarker("kazan-chat-rest.txt", "chat");
            Path inner = aMarker("kazan-chat-services.txt", "chat/service");

            // Act: the trees are scanned.
            List<String> violations = scan(Map.of());

            // Assert: the nested prefix is reported with both markers.
            assertThat(violations).containsExactly(inner + ": prefix chat/service lies inside prefix chat of " + outer);
        }

        @Test
        @DisplayName("A pending prefix that matches no file fails, so a typo cannot hide a package")
        void pendingPrefixMatchingNoFile_fails() throws IOException {
            // Arrange
            // A marker names a package that does not exist.
            aMainClass("chat/Lister.java", "package x;", "class Lister { }");
            Path marker = aMarker("kazan-chat.txt", "chta/");

            // Act: the trees are scanned.
            List<String> violations = scan(Map.of());

            // Assert: the prefix is reported.
            assertThat(violations).containsExactly(marker + ": prefix chta/ matches no file");
        }

        /** A Java file in the main tree of the temporary project. */
        private Path aMainClass(String relativePath, String... lines) throws IOException {
            return aFile(mainRoot().resolve(relativePath), lines);
        }

        /** A Java file in the test tree of the temporary project. */
        private Path aTestClass(String relativePath, String... lines) throws IOException {
            return aFile(testRoot().resolve(relativePath), lines);
        }

        /** A pending marker that lists these prefixes. */
        private Path aMarker(String name, String... prefixes) throws IOException {
            return aFile(pendingMarkers().resolve(name), prefixes);
        }

        /** Scans the temporary project with these kept compute calls. */
        private List<String> scan(Map<String, Integer> keptComputeCalls) throws IOException {
            return ExplicitJavaScanner.findViolations(mainRoot(), testRoot(), pendingMarkers(), keptComputeCalls);
        }

        private Path aFile(Path file, String... lines) throws IOException {
            Files.createDirectories(file.getParent());
            Files.write(file, List.of(lines));
            return file;
        }

        private Path mainRoot() {
            return directory.resolve("main");
        }

        private Path testRoot() {
            return directory.resolve("test");
        }

        private Path pendingMarkers() {
            return directory.resolve("pending");
        }
    }

    /** One line per construct the scan reports, with the name the finding uses. */
    static List<Arguments> offendingLines() {
        List<Arguments> offendingLines = new ArrayList<>();
        offendingLines.add(Arguments.of("stream()", "    Object names = list.stream();"));
        offendingLines.add(Arguments.of("parallelStream()", "    Object names = list.parallelStream();"));
        offendingLines.add(Arguments.of("java.util.stream", "    java.util.stream.Stream<String> names;"));
        offendingLines.add(Arguments.of("Collectors", "    Object names = Collectors.toList();"));
        offendingLines.add(Arguments.of("primitive stream", "    Object numbers = IntStream.range(0, 3);"));
        offendingLines.add(Arguments.of("Optional.ifPresent", "    void show() { found.ifPresent(this::print); }"));
        offendingLines.add(Arguments.of("Optional.ifPresentOrElse", "    void show() { found.ifPresentOrElse(this::print, this::skip); }"));
        offendingLines.add(Arguments.of("Optional.orElseGet", "    Object name = found.orElseGet(String::new);"));
        offendingLines.add(Arguments.of("merge with a function", "    void add() { counts.merge(key, 1, Integer::sum); }"));
        offendingLines.add(Arguments.of("forEach with a function", "    void show() { names.forEach(name -> print(name)); }"));
        offendingLines.add(Arguments.of("removeIf with a function", "    void drop() { names.removeIf(String::isBlank); }"));
        offendingLines.add(Arguments.of("replaceAll with a function", "    void trim() { names.replaceAll(name -> name.strip()); }"));
        offendingLines.add(Arguments.of("ternary", "    int size = empty ? 0 : 1;"));
        offendingLines.add(Arguments.of("map.computeIfAbsent( is not a kept compute call", "    void add() { map.computeIfAbsent(key, k -> new Object()); }"));
        offendingLines.add(Arguments.of("map.computeIfPresent( is not a kept compute call", "    void add() { map.computeIfPresent(key, (k, v) -> v); }"));
        offendingLines.add(Arguments.of("map.compute( is not a kept compute call", "    void add() { map.compute(key, (k, v) -> v); }"));
        return offendingLines;
    }
}
