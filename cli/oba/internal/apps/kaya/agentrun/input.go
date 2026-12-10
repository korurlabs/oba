package agentrun

import (
	"bufio"
	"bytes"
	"errors"
	"fmt"
	"io"
	"os"
	"strings"
	"unicode/utf16"
	"unicode/utf8"
)

// The limits the API puts on what a run sends. The API counts characters as UTF-16 code units,
// so the CLI counts them the same way and refuses an oversize text before it is sent.
const (
	MaxPlanLength       = 200_000
	MaxScopeEntries     = 200
	MaxScopeEntryLength = 500
)

// ErrBlankText is wrapped by the refusal of a text that is empty or only white space, for a
// command whose API field may be left empty.
var ErrBlankText = errors.New("empty")

// ReadText reads the UTF-8 text file path for a field the API limits to maxLength UTF-16 code units.
// flag names the file in the errors.
func ReadText(flag, path string, maxLength int) (string, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return "", fmt.Errorf("%s: %w", flag, err)
	}
	return checkText(flag, path, raw, maxLength)
}

// ReadTextOrStdin reads the text like ReadText, from stdin when path is "-", so a session can pipe
// a text it wrote without a file.
func ReadTextOrStdin(flag, path string, stdin io.Reader, maxLength int) (string, error) {
	if path != "-" {
		return ReadText(flag, path, maxLength)
	}
	raw, err := io.ReadAll(stdin)
	if err != nil {
		return "", fmt.Errorf("%s: %w", flag, err)
	}
	return checkText(flag, "stdin", raw, maxLength)
}

// checkText refuses raw, read from the file path names, unless it is UTF-8 text that is not blank
// and within maxLength UTF-16 code units.
func checkText(flag, path string, raw []byte, maxLength int) (string, error) {
	if !utf8.Valid(raw) {
		return "", fmt.Errorf("%s: %s is not UTF-8 text", flag, path)
	}
	text := string(raw)
	if strings.TrimSpace(text) == "" {
		return "", fmt.Errorf("%s: %s is %w", flag, path, ErrBlankText)
	}
	if n := length(text); n > maxLength {
		return "", fmt.Errorf("%s: %s has %d UTF-16 code units; the API takes at most %d", flag, path, n, maxLength)
	}
	return text, nil
}

// ReadScope reads the file scope of a plan from path: one repository path per line, trimmed,
// blank lines skipped. The plan's scope is what a later build run may change. A file of blank
// lines gives an empty, never a nil, scope, so that the request sends [] rather than null: a
// drill that changes no file has an empty scope, and the API refuses one on any other ticket.
func ReadScope(path string) ([]string, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil, fmt.Errorf("--scope-file: %w", err)
	}
	if !utf8.Valid(raw) {
		return nil, fmt.Errorf("--scope-file: %s is not UTF-8 text", path)
	}
	entries := []string{}
	scanner := bufio.NewScanner(bytes.NewReader(raw))
	scanner.Buffer(make([]byte, 0, 64*1024), len(raw)+1)
	for scanner.Scan() {
		entry := strings.TrimSpace(scanner.Text())
		if entry == "" {
			continue
		}
		if n := length(entry); n > MaxScopeEntryLength {
			return nil, fmt.Errorf("--scope-file: a path in %s has %d UTF-16 code units; the API takes at most %d", path, n, MaxScopeEntryLength)
		}
		entries = append(entries, entry)
	}
	if err := scanner.Err(); err != nil {
		return nil, fmt.Errorf("--scope-file: %w", err)
	}
	if len(entries) > MaxScopeEntries {
		return nil, fmt.Errorf("--scope-file: %s names %d paths; the API takes at most %d", path, len(entries), MaxScopeEntries)
	}
	return entries, nil
}

// length counts s in UTF-16 code units, as the API's size checks do.
func length(s string) int {
	n := 0
	for _, r := range s {
		n += utf16.RuneLen(r)
	}
	return n
}

// cut shortens s to at most limit UTF-16 code units, the last of them an ellipsis.
func cut(s string, limit int) string {
	if length(s) <= limit {
		return s
	}
	n := 0
	for i, r := range s {
		n += utf16.RuneLen(r)
		if n >= limit {
			return s[:i] + "…"
		}
	}
	return s
}
