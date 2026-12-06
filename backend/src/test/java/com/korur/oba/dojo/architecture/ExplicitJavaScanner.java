package com.korur.oba.dojo.architecture;

// 3. Java SDK
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the Java constructs the backend writes out as plain loops and branches, so that every
 * method reads as explicit steps: streams and collectors, the ternary operator, the Map helpers
 * that take a function, and the callbacks on Optional and on collections.
 *
 * Comments and string, char and text-block literals are blanked before the search, so a word in
 * a log message or a Javadoc never counts. Line breaks are kept, so every finding names its line.
 *
 * Two lists narrow the search. The kept compute calls are the atomic per-key updates of a
 * concurrent map that stay for now; each is named by its file and its call, with the number of
 * such calls the file may hold. The pending markers name the packages and classes that still have
 * to be rewritten; their files are skipped until the marker is deleted.
 */
final class ExplicitJavaScanner {

    private static final Map<String, Pattern> FORBIDDEN_CONSTRUCTS = forbiddenConstructs();
    private static final Pattern COMPUTE_CALL = Pattern.compile("\\.\\s*(computeIfAbsent|computeIfPresent|compute)\\s*\\(");
    private static final Pattern CALLBACK_CALL = Pattern.compile("\\.\\s*(merge|forEach|removeIf|replaceAll)\\s*\\(");
    private static final String KEY_SEPARATOR = "|";
    private static final String MARKER_SUFFIX = ".txt";

    private ExplicitJavaScanner() {
    }

    /**
     * Every finding in the two source trees, as "file:line: construct", followed by the problems
     * of the kept compute calls and of the pending markers. An empty list means the code is clean.
     *
     * @param mainRoot          the root package directory of the main sources
     * @param testRoot          the root package directory of the test sources
     * @param pendingDirectory  the directory of the pending marker files
     * @param keptComputeCalls  "path under mainRoot|receiver.method(" to the number of such calls allowed in that file
     */
    static List<String> findViolations(Path mainRoot, Path testRoot, Path pendingDirectory,
                                       Map<String, Integer> keptComputeCalls) throws IOException {
        List<String> violations = new ArrayList<>();
        Map<String, Path> pendingPrefixes = readPendingPrefixes(pendingDirectory, violations);
        List<Path> mainFiles = findJavaFilesUnder(mainRoot);
        List<Path> testFiles = findJavaFilesUnder(testRoot);
        reportPrefixesThatMatchNoFile(pendingPrefixes, mainRoot, mainFiles, testRoot, testFiles, violations);

        Map<String, Integer> keptComputeCallsFound = new TreeMap<>();
        Set<String> keptComputeFilesSkipped = new TreeSet<>();
        // Look at every main file; only main code may hold a kept compute call.
        for (Path file : mainFiles) {
            String relativePath = relativePathOf(mainRoot, file);
            // A file still waiting to be rewritten is not checked yet.
            if (isPending(relativePath, pendingPrefixes)) {
                keptComputeFilesSkipped.add(relativePath);
                continue;
            }
            scanFile(file, relativePath, keptComputeCalls, keptComputeCallsFound, violations);
        }
        // Look at every test file; a compute call there is never kept.
        for (Path file : testFiles) {
            String relativePath = relativePathOf(testRoot, file);
            // A file still waiting to be rewritten is not checked yet.
            if (isPending(relativePath, pendingPrefixes)) {
                continue;
            }
            scanFile(file, relativePath, Map.of(), keptComputeCallsFound, violations);
        }
        reportKeptComputeCountsThatDiffer(keptComputeCalls, keptComputeCallsFound, keptComputeFilesSkipped, violations);
        return violations;
    }

    /** The searched constructs, by the name a finding reports, in the order a line is reported. */
    private static Map<String, Pattern> forbiddenConstructs() {
        Map<String, Pattern> constructs = new LinkedHashMap<>();
        constructs.put("stream()", Pattern.compile("\\.\\s*stream\\s*\\("));
        constructs.put("parallelStream()", Pattern.compile("\\.\\s*parallelStream\\s*\\("));
        constructs.put("java.util.stream", Pattern.compile("\\bjava\\s*\\.\\s*util\\s*\\.\\s*stream\\b"));
        constructs.put("Collectors", Pattern.compile("\\bCollectors\\s*\\."));
        constructs.put("primitive stream", Pattern.compile("\\b(IntStream|LongStream|DoubleStream)\\b"));
        constructs.put("Optional.ifPresent", Pattern.compile("\\.\\s*ifPresent\\s*\\("));
        constructs.put("Optional.ifPresentOrElse", Pattern.compile("\\.\\s*ifPresentOrElse\\s*\\("));
        constructs.put("Optional.orElseGet", Pattern.compile("\\.\\s*orElseGet\\s*\\("));
        return constructs;
    }

    /** Every .java file under the root, sorted by path; a missing root holds none. */
    private static List<Path> findJavaFilesUnder(Path root) throws IOException {
        List<Path> javaFiles = new ArrayList<>();
        // A tree without the directory, such as a test fixture with main code only, holds no file.
        if (!Files.isDirectory(root)) {
            return javaFiles;
        }
        // Keep the Java sources; resources and other files are not code.
        for (Path file : ProjectFiles.findFilesUnder(root)) {
            if (file.toString().endsWith(".java")) {
                javaFiles.add(file);
            }
        }
        return javaFiles;
    }

    /** The path of the file under the root package, with forward slashes on every system. */
    private static String relativePathOf(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    /**
     * Reads every marker file; each line names a prefix of a path under the root package. Two
     * prefixes where one starts with the other are refused, so a package inside another one is
     * checked as soon as its own marker goes.
     */
    private static Map<String, Path> readPendingPrefixes(Path pendingDirectory, List<String> violations) throws IOException {
        Map<String, Path> pendingPrefixes = new TreeMap<>();
        // Without the directory nothing is pending, and every file is checked.
        if (!Files.isDirectory(pendingDirectory)) {
            return pendingPrefixes;
        }
        List<Path> markerFiles = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(pendingDirectory)) {
            // Only the marker text files count; anything else in the directory is ignored.
            for (Path entry : entries) {
                if (Files.isRegularFile(entry) && entry.getFileName().toString().endsWith(MARKER_SUFFIX)) {
                    markerFiles.add(entry);
                }
            }
        }
        markerFiles.sort(null);
        // Collect every prefix with the marker that names it.
        for (Path markerFile : markerFiles) {
            for (String line : Files.readAllLines(markerFile)) {
                String prefix = line.strip();
                // An empty line separates nothing and names no package.
                if (prefix.isEmpty()) {
                    continue;
                }
                // The same prefix in two places would leave it pending after one marker is deleted.
                if (pendingPrefixes.containsKey(prefix)) {
                    violations.add(markerFile + ": prefix " + prefix + " is also listed in " + pendingPrefixes.get(prefix));
                    continue;
                }
                pendingPrefixes.put(prefix, markerFile);
            }
        }
        reportNestedPrefixes(pendingPrefixes, violations);
        return pendingPrefixes;
    }

    /** Refuses a prefix that lies inside another one, since it would stay hidden when its own marker is deleted. */
    private static void reportNestedPrefixes(Map<String, Path> pendingPrefixes, List<String> violations) {
        // Compare every prefix with every other one.
        for (Map.Entry<String, Path> inner : pendingPrefixes.entrySet()) {
            for (Map.Entry<String, Path> outer : pendingPrefixes.entrySet()) {
                // A prefix that starts with a different one is nested inside it.
                if (!inner.getKey().equals(outer.getKey()) && inner.getKey().startsWith(outer.getKey())) {
                    violations.add(inner.getValue() + ": prefix " + inner.getKey() + " lies inside prefix "
                            + outer.getKey() + " of " + outer.getValue());
                }
            }
        }
    }

    /** Refuses a prefix that names no file in either tree, so a typo cannot hide a package forever. */
    private static void reportPrefixesThatMatchNoFile(Map<String, Path> pendingPrefixes, Path mainRoot, List<Path> mainFiles,
                                                      Path testRoot, List<Path> testFiles, List<String> violations) {
        // Look for at least one main or test file under every prefix.
        for (Map.Entry<String, Path> pending : pendingPrefixes.entrySet()) {
            boolean prefixMatchesAFile = matchesAFile(pending.getKey(), mainRoot, mainFiles)
                    || matchesAFile(pending.getKey(), testRoot, testFiles);
            if (!prefixMatchesAFile) {
                violations.add(pending.getValue() + ": prefix " + pending.getKey() + " matches no file");
            }
        }
    }

    /** Whether any of the files lies under the prefix. */
    private static boolean matchesAFile(String prefix, Path root, List<Path> files) {
        // Stop at the first file under the prefix.
        for (Path file : files) {
            if (relativePathOf(root, file).startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the file is still waiting to be rewritten. */
    private static boolean isPending(String relativePath, Map<String, Path> pendingPrefixes) {
        // Stop at the first prefix the path starts with.
        for (String prefix : pendingPrefixes.keySet()) {
            if (relativePath.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** Reports every searched construct in one file, and tallies its kept compute calls. */
    private static void scanFile(Path file, String relativePath, Map<String, Integer> keptComputeCalls,
                                 Map<String, Integer> keptComputeCallsFound, List<String> violations) throws IOException {
        String code = blankCommentsAndLiterals(Files.readString(file));
        // Report each simple construct wherever it appears.
        for (Map.Entry<String, Pattern> construct : FORBIDDEN_CONSTRUCTS.entrySet()) {
            Matcher matcher = construct.getValue().matcher(code);
            while (matcher.find()) {
                violations.add(file + ":" + lineOf(code, matcher.start()) + ": " + construct.getKey());
            }
        }
        reportCallbackCalls(file, code, violations);
        reportTernaries(file, code, violations);
        reportComputeCalls(file, relativePath, code, keptComputeCalls, keptComputeCallsFound, violations);
    }

    /** Reports merge, forEach, removeIf and replaceAll when they are handed a lambda or a method reference. */
    private static void reportCallbackCalls(Path file, String code, List<String> violations) {
        Matcher matcher = CALLBACK_CALL.matcher(code);
        // A call with plain values, such as String.replaceAll with two texts, is fine.
        while (matcher.find()) {
            String arguments = argumentsOf(code, matcher.end() - 1);
            if (arguments.contains("->") || arguments.contains("::")) {
                violations.add(file + ":" + lineOf(code, matcher.start()) + ": " + matcher.group(1) + " with a function");
            }
        }
    }

    /** Reports every question mark that is not a generic wildcard such as Class<?> or ? extends T. */
    private static void reportTernaries(Path file, String code, List<String> violations) {
        // Look at every question mark left after comments and literals are blanked.
        for (int index = code.indexOf('?'); index >= 0; index = code.indexOf('?', index + 1)) {
            if (!isGenericWildcard(code, index)) {
                violations.add(file + ":" + lineOf(code, index) + ": ternary");
            }
        }
    }

    /** Whether the question mark at the index stands for an unknown type argument. */
    private static boolean isGenericWildcard(String code, int index) {
        char before = nearestNonBlankBefore(code, index);
        // A wildcard opens a type argument list or follows another type argument: <? or , ?.
        if (before == '<' || before == ',') {
            return true;
        }
        String after = code.substring(index + 1).stripLeading();
        // A wildcard closes the list, is followed by another type argument, or is bounded.
        return after.startsWith(">") || after.startsWith(",") || after.startsWith("extends ") || after.startsWith("super ");
    }

    /**
     * Reports a compute call that is not on the kept list, and counts the kept ones per file, so a
     * file with more or fewer of them than listed fails afterwards.
     */
    private static void reportComputeCalls(Path file, String relativePath, String code, Map<String, Integer> keptComputeCalls,
                                           Map<String, Integer> keptComputeCallsFound, List<String> violations) {
        Matcher matcher = COMPUTE_CALL.matcher(code);
        // Name every compute call by its receiver and method, as written.
        while (matcher.find()) {
            String call = receiverOf(code, matcher.start()) + "." + matcher.group(1) + "(";
            String key = relativePath + KEY_SEPARATOR + call;
            // A listed call is only counted here; any other compute call is a finding at once.
            if (keptComputeCalls.containsKey(key)) {
                keptComputeCallsFound.put(key, keptComputeCallsFound.getOrDefault(key, 0) + 1);
            } else {
                violations.add(file + ":" + lineOf(code, matcher.start()) + ": " + call + " is not a kept compute call");
            }
        }
    }

    /** Fails a kept call whose file holds more or fewer such calls than listed, so the list only ever shrinks. */
    private static void reportKeptComputeCountsThatDiffer(Map<String, Integer> keptComputeCalls, Map<String, Integer> keptComputeCallsFound,
                                                          Set<String> keptComputeFilesSkipped, List<String> violations) {
        // Compare every listed call with what the files hold.
        for (Map.Entry<String, Integer> kept : new TreeMap<>(keptComputeCalls).entrySet()) {
            String relativePath = kept.getKey().substring(0, kept.getKey().indexOf(KEY_SEPARATOR));
            // A file still waiting to be rewritten is not counted yet.
            if (keptComputeFilesSkipped.contains(relativePath)) {
                continue;
            }
            int found = keptComputeCallsFound.getOrDefault(kept.getKey(), 0);
            if (found != kept.getValue()) {
                violations.add(kept.getKey() + ": found " + found + " such calls, the kept list allows " + kept.getValue());
            }
        }
    }

    /**
     * The receiver written before the dot at the index, without spaces: a name, a chain of names,
     * or calls such as tracked.sendWindows().
     */
    private static String receiverOf(String code, int dotIndex) {
        int start = dotIndex;
        int index = dotIndex - 1;
        // Walk back over names, dots and the arguments of calls in the chain.
        while (index >= 0) {
            index = skipBlanksBackwards(code, index);
            // A closing parenthesis belongs to a call: jump to its opening one.
            if (index >= 0 && code.charAt(index) == ')') {
                index = matchingOpenParenthesis(code, index) - 1;
                index = skipBlanksBackwards(code, index);
            }
            int nameEnd = index;
            // Take the name of the variable, field or method.
            while (index >= 0 && Character.isJavaIdentifierPart(code.charAt(index))) {
                index--;
            }
            // Nothing that can be part of a receiver precedes: the receiver starts after it.
            if (index == nameEnd) {
                break;
            }
            start = index + 1;
            int beforeName = skipBlanksBackwards(code, index);
            // A dot before the name continues the chain; anything else ends it.
            if (beforeName < 0 || code.charAt(beforeName) != '.') {
                break;
            }
            index = beforeName - 1;
        }
        return code.substring(start, dotIndex).replaceAll("\\s+", "");
    }

    /** The text between the parenthesis at the index and the one that closes it. */
    private static String argumentsOf(String code, int openIndex) {
        int depth = 0;
        // Count nested parentheses until the opening one is closed.
        for (int index = openIndex; index < code.length(); index++) {
            char character = code.charAt(index);
            if (character == '(') {
                depth++;
            } else if (character == ')') {
                depth--;
                if (depth == 0) {
                    return code.substring(openIndex + 1, index);
                }
            }
        }
        return code.substring(openIndex + 1);
    }

    /** The index of the parenthesis that the closing one at the index closes. */
    private static int matchingOpenParenthesis(String code, int closeIndex) {
        int depth = 0;
        // Count nested parentheses backwards until the closing one is opened.
        for (int index = closeIndex; index >= 0; index--) {
            char character = code.charAt(index);
            if (character == ')') {
                depth++;
            } else if (character == '(') {
                depth--;
                if (depth == 0) {
                    return index;
                }
            }
        }
        return 0;
    }

    /** The index of the nearest character at or before the index that is not white space, or -1. */
    private static int skipBlanksBackwards(String code, int index) {
        int position = index;
        // Step back over spaces, tabs and line breaks.
        while (position >= 0 && Character.isWhitespace(code.charAt(position))) {
            position--;
        }
        return position;
    }

    /** The nearest character before the index that is not white space, or a space at the start of the file. */
    private static char nearestNonBlankBefore(String code, int index) {
        int position = skipBlanksBackwards(code, index - 1);
        // At the very start there is nothing before.
        if (position < 0) {
            return ' ';
        }
        return code.charAt(position);
    }

    /** The line number, counted from 1, of the character at the offset. */
    private static int lineOf(String code, int offset) {
        int line = 1;
        // Count the line breaks before the offset.
        for (int index = 0; index < offset; index++) {
            if (code.charAt(index) == '\n') {
                line++;
            }
        }
        return line;
    }

    /**
     * The source with every comment and every string, char and text-block literal replaced by
     * spaces. Line breaks stay, so line numbers do not move.
     */
    private static String blankCommentsAndLiterals(String source) {
        StringBuilder code = new StringBuilder(source.length());
        int index = 0;
        // Copy code as it is and blank each comment or literal from its opening to its closing.
        while (index < source.length()) {
            if (source.startsWith("//", index)) {
                index = blankUntil(source, index, "\n", false, code);
            } else if (source.startsWith("/*", index)) {
                index = blankUntil(source, index + 2, "*/", false, code, "/*");
            } else if (source.startsWith("\"\"\"", index)) {
                index = blankUntil(source, index + 3, "\"\"\"", true, code, "\"\"\"");
            } else if (source.charAt(index) == '"') {
                index = blankUntil(source, index + 1, "\"", true, code, "\"");
            } else if (source.charAt(index) == '\'') {
                index = blankUntil(source, index + 1, "'", true, code, "'");
            } else {
                code.append(source.charAt(index));
                index++;
            }
        }
        return code.toString();
    }

    /** Blanks a comment or literal whose opening is already consumed, through its closing text. */
    private static int blankUntil(String source, int from, String closing, boolean escapes, StringBuilder code, String opening) {
        appendBlanks(opening, code);
        return blankUntil(source, from, closing, escapes, code);
    }

    /**
     * Blanks from the index through the closing text and returns the index after it. A line
     * comment stops before its line break, which stays.
     */
    private static int blankUntil(String source, int from, String closing, boolean escapes, StringBuilder code) {
        int index = from;
        // Blank character by character until the closing text.
        while (index < source.length()) {
            // A backslash in a literal escapes the next character, which can then not close it.
            if (escapes && source.charAt(index) == '\\' && index + 1 < source.length()) {
                appendBlanks(source.substring(index, index + 2), code);
                index += 2;
                continue;
            }
            if (source.startsWith(closing, index)) {
                // The line break that ends a line comment is code, not comment.
                if (!"\n".equals(closing)) {
                    appendBlanks(closing, code);
                    index += closing.length();
                }
                return index;
            }
            appendBlanks(source.substring(index, index + 1), code);
            index++;
        }
        return index;
    }

    /** Appends one space per character, keeping line breaks. */
    private static void appendBlanks(String text, StringBuilder code) {
        // A line break stays so the following lines keep their numbers.
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) == '\n') {
                code.append('\n');
            } else {
                code.append(' ');
            }
        }
    }
}
