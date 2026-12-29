package agentrun

import (
	"fmt"
	"strings"
	"unicode"
)

// hiddenCategories are the Unicode categories that hold nothing a reader can see: control and
// format characters, private use, surrogates and the line and paragraph separators.
var hiddenCategories = []*unicode.RangeTable{
	unicode.Cc, unicode.Cf, unicode.Co, unicode.Cs, unicode.Zl, unicode.Zp,
}

// hiddenCharacters are the hidden characters whose category also holds visible ones, so they are
// listed one by one. The ranges include code points that are not assigned yet but that Unicode
// already tells a renderer to draw as nothing.
var hiddenCharacters = &unicode.RangeTable{
	R16: []unicode.Range16{
		{Lo: 0x034f, Hi: 0x034f, Stride: 1}, // combining grapheme joiner
		{Lo: 0x115f, Hi: 0x1160, Stride: 1}, // blank Hangul letters
		{Lo: 0x17b4, Hi: 0x17b5, Stride: 1}, // blank Khmer vowels
		{Lo: 0x180b, Hi: 0x180f, Stride: 1}, // Mongolian variation selectors and vowel separator
		{Lo: 0x2065, Hi: 0x2065, Stride: 1}, // unassigned, ignorable
		{Lo: 0x2800, Hi: 0x2800, Stride: 1}, // blank Braille cell
		{Lo: 0x3164, Hi: 0x3164, Stride: 1}, // blank Hangul letter
		{Lo: 0xfe00, Hi: 0xfe0f, Stride: 1}, // variation selectors
		{Lo: 0xffa0, Hi: 0xffa0, Stride: 1}, // blank halfwidth Hangul letter
		{Lo: 0xfff0, Hi: 0xfff8, Stride: 1}, // unassigned, ignorable
	},
	R32: []unicode.Range32{
		{Lo: 0x16fe4, Hi: 0x16fe4, Stride: 1}, // Khitan filler
		{Lo: 0x1d159, Hi: 0x1d159, Stride: 1}, // null notehead
		{Lo: 0xe0000, Hi: 0xe0fff, Stride: 1}, // tags, more variation selectors, ignorable
	},
}

// showHidden writes each character of text that a reader cannot see as a visible marker of its code
// point, such as U+202E between angle brackets. A hidden character can hide or reorder words or
// control the terminal, so the reader must see that it was there. The set is the one the API marks
// hidden characters by.
//
// Tab and newline stay, and CR LF becomes a newline. Any other carriage return is marked, unlike in
// the API, because on a terminal it lets a text overwrite its own line. A byte that is not valid
// UTF-8 becomes U+FFFD, the visible replacement character: written as it is, a terminal could take
// it for a control. Marking a marked text again changes nothing.
func showHidden(text string) string {
	var b strings.Builder
	b.Grow(len(text))
	// Ranging over a string yields U+FFFD for each byte that is not valid UTF-8.
	for _, r := range strings.ReplaceAll(text, "\r\n", "\n") {
		if isHidden(r) {
			_, _ = fmt.Fprintf(&b, "\u27e8U+%04X\u27e9", r)
			continue
		}
		b.WriteRune(r)
	}
	return b.String()
}

// isHidden reports a character that a reader cannot see, other than tab and newline.
func isHidden(r rune) bool {
	if r == '\t' || r == '\n' {
		return false
	}
	return unicode.In(r, hiddenCategories...) || unicode.Is(hiddenCharacters, r)
}
