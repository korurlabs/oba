package compliance

import (
	"fmt"
	"regexp"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// kalkanKeyPattern is the key of an item in Kalkan, the ISMS library the asset inventory and the
// risk register come from: a prefix, a dash and a number, such as BM-07, R-09 or BW-03.
var kalkanKeyPattern = regexp.MustCompile(`^[A-Z][A-Z0-9]{0,9}-([0-9]+)$`)

// kalkanNotePattern finds the note an import leaves in a description: a line of its own that
// reads "Kalkan: BM-07".
var kalkanNotePattern = regexp.MustCompile(`(?m)^Kalkan: ([A-Z][A-Z0-9]{0,9}-[0-9]+)[ \t]*$`)

// kalkanNotePrefix starts the note that records the Kalkan key of an imported item.
const kalkanNotePrefix = "Kalkan: "

// kalkanNumber is the number of a Kalkan key, or false when key does not have the shape.
func kalkanNumber(key string) (int, bool) {
	m := kalkanKeyPattern.FindStringSubmatch(key)
	if m == nil {
		return 0, false
	}
	n, err := strconv.Atoi(m[1])
	if err != nil {
		return 0, false
	}
	return n, true
}

// withKalkanNote is the description of an imported item: the file's text with the note
// "Kalkan: <key>" on a line of its own after a blank line, so that Markdown shows it as its own
// paragraph, or the note alone when the file has no text. Kazan hands out keys of its own, so the
// note is the only link back to the Kalkan page the item came from, and what a later run finds the
// item by.
func withKalkanNote(description, key string) string {
	description = strings.TrimSpace(description)
	note := kalkanNotePrefix + key
	if description == "" {
		return note
	}
	return description + "\n\n" + note
}

// kalkanKeys are the Kalkan keys the notes of a description name.
func kalkanKeys(description *string) []string {
	if description == nil {
		return nil
	}
	var keys []string
	for _, m := range kalkanNotePattern.FindAllStringSubmatch(*description, -1) {
		keys = append(keys, m[1])
	}
	return keys
}

// kalkanIndex maps each Kalkan key to the stored items whose description notes it. More than one
// item for a key means the note was copied by hand; an import then refuses that key rather than
// guess which item it meant.
type kalkanIndex[T any] struct {
	items map[string][]T
	key   func(T) string
}

func newKalkanIndex[T any](list []T, description func(T) *string, key func(T) string) kalkanIndex[T] {
	idx := kalkanIndex[T]{items: map[string][]T{}, key: key}
	for _, item := range list {
		for _, k := range kalkanKeys(description(item)) {
			idx.items[k] = append(idx.items[k], item)
		}
	}
	return idx
}

// find returns the one item noted with the Kalkan key, whether there is one, and the problem when
// several items carry the note.
func (idx kalkanIndex[T]) find(kalkanKey string) (T, bool, string) {
	var zero T
	items := idx.items[kalkanKey]
	switch len(items) {
	case 0:
		return zero, false, ""
	case 1:
		return items[0], true, ""
	default:
		keys := make([]string, len(items))
		for i, item := range items {
			keys[i] = guardrail.OneLine(idx.key(item))
		}
		return zero, false, fmt.Sprintf("%s is noted (%q) on %s; keep the note on one of them", kalkanKey,
			kalkanNotePrefix+kalkanKey, strings.Join(keys, ", "))
	}
}
