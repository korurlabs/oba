package agentrun

import (
	"fmt"
	"testing"
	"unicode/utf8"
)

// checkHidden checks that showHidden marks r, or keeps it, in its place between two letters.
func checkHidden(t *testing.T, r rune, hidden bool) {
	t.Helper()
	want := "a" + string(r) + "b"
	if hidden {
		want = fmt.Sprintf("a\u27e8U+%04X\u27e9b", r)
	}
	if got := showHidden("a" + string(r) + "b"); got != want {
		t.Errorf("U+%04X: got %+q, want %+q", r, got, want)
	}
}

// TestShowHiddenMarksHiddenCategories checks that a character of each hidden category becomes the
// marker of its code point. A surrogate cannot stand in a Go string as a character: see
// TestShowHiddenReplacesInvalidUTF8.
func TestShowHiddenMarksHiddenCategories(t *testing.T) {
	for name, characters := range map[string][]rune{
		"control":             {0x00, 0x07, 0x08, 0x0b, 0x0c, 0x1b, 0x1f, 0x7f, 0x80, 0x85, 0x9b, 0x9f},
		"format":              {0xad, 0x061c, 0x200b, 0x200d, 0x200e, 0x202a, 0x202e, 0x2066, 0x2069, 0xfeff, 0xe0041},
		"private use":         {0xe000, 0xf8ff, 0xf0000, 0x10fffd},
		"line separator":      {0x2028},
		"paragraph separator": {0x2029},
	} {
		t.Run(name, func(t *testing.T) {
			for _, r := range characters {
				checkHidden(t, r, true)
			}
		})
	}
}

// TestShowHiddenMarksListedRanges checks that every character of each listed range is marked and
// that its neighbours are not, except those that are hidden by their own category.
func TestShowHiddenMarksListedRanges(t *testing.T) {
	for _, tc := range []struct {
		low, high                 rune
		hiddenBefore, hiddenAfter bool
	}{
		{low: 0x034f, high: 0x034f},
		{low: 0x115f, high: 0x1160},
		{low: 0x17b4, high: 0x17b5},
		{low: 0x180b, high: 0x180f},
		// Between two format characters: the invisible plus and the left-to-right isolate.
		{low: 0x2065, high: 0x2065, hiddenBefore: true, hiddenAfter: true},
		{low: 0x2800, high: 0x2800},
		{low: 0x3164, high: 0x3164},
		{low: 0xfe00, high: 0xfe0f},
		{low: 0xffa0, high: 0xffa0},
		// Followed by a format character, the interlinear annotation anchor.
		{low: 0xfff0, high: 0xfff8, hiddenAfter: true},
		{low: 0x16fe4, high: 0x16fe4},
		{low: 0x1d159, high: 0x1d159},
		{low: 0xe0000, high: 0xe0fff},
	} {
		t.Run(fmt.Sprintf("U+%04X-%04X", tc.low, tc.high), func(t *testing.T) {
			checkHidden(t, tc.low-1, tc.hiddenBefore)
			for r := tc.low; r <= tc.high; r++ {
				checkHidden(t, r, true)
			}
			checkHidden(t, tc.high+1, tc.hiddenAfter)
		})
	}
}

// TestShowHiddenLineBreaks checks that tab and newline stay, that CR LF becomes a newline and that
// any other carriage return is marked, as it would let a text overwrite its own line.
func TestShowHiddenLineBreaks(t *testing.T) {
	for name, tc := range map[string]struct{ text, want string }{
		"tab":            {"one\ttwo", "one\ttwo"},
		"newline":        {"one\n\ntwo\n", "one\n\ntwo\n"},
		"CR LF":          {"one\r\ntwo\r\n", "one\ntwo\n"},
		"lone CR":        {"one\rtwo", "one\u27e8U+000D\u27e9two"},
		"CR at the end":  {"one\r", "one\u27e8U+000D\u27e9"},
		"CR before CRLF": {"one\r\r\ntwo", "one\u27e8U+000D\u27e9\ntwo"},
		"LF before CR":   {"one\n\rtwo", "one\n\u27e8U+000D\u27e9two"},
	} {
		t.Run(name, func(t *testing.T) {
			if got := showHidden(tc.text); got != tc.want {
				t.Fatalf("got %+q, want %+q", got, tc.want)
			}
		})
	}
}

// TestShowHiddenKeepsVisibleText checks that a text a reader can see in full is not changed, a
// marker that is already there included.
func TestShowHiddenKeepsVisibleText(t *testing.T) {
	for name, text := range map[string]string{
		"empty":                 "",
		"accents":               "caf\u00e9 nai\u0308ve",
		"emoji":                 "done \U0001f600",
		"no-break space":        "one\u00a0two",
		"replacement character": "one\ufffdtwo",
		"marker":                "a\u27e8U+202E\u27e9b",
	} {
		t.Run(name, func(t *testing.T) {
			if got := showHidden(text); got != text {
				t.Fatalf("got %+q, want %+q", got, text)
			}
		})
	}
}

// TestShowHiddenReplacesInvalidUTF8 checks that no byte outside valid UTF-8 is passed on: a terminal
// could take the lone byte 9B for the start of a control sequence.
func TestShowHiddenReplacesInvalidUTF8(t *testing.T) {
	for name, tc := range map[string]struct{ text, want string }{
		"control byte":        {"a\x9b2Jb", "a\ufffd2Jb"},
		"cut sequence":        {"a\xe2\x80", "a\ufffd\ufffd"},
		"encoded surrogate":   {"a\xed\xa0\xbdb", "a\ufffd\ufffd\ufffdb"},
		"overlong ESC":        {"a\xc0\x9bb", "a\ufffd\ufffdb"},
		"beside a hidden one": {"\xff\u202e\xff", "\ufffd\u27e8U+202E\u27e9\ufffd"},
	} {
		t.Run(name, func(t *testing.T) {
			got := showHidden(tc.text)
			if got != tc.want || !utf8.ValidString(got) {
				t.Fatalf("got %+q, want %+q", got, tc.want)
			}
		})
	}
}
