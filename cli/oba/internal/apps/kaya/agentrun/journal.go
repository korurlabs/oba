package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"math"
	"strings"
	"unicode/utf8"

	kayaclient "github.com/korurlabs/oba-cli/internal/apps/kaya/client"
)

// MaxJournalTextLength is the most characters the API takes in one text of a journal entry, in the
// reason and the expectation of a proposed action, and in the reason of a verdict on one. It counts
// code points here, not UTF-16 code units as for a plan, so an emoji counts once.
const MaxJournalTextLength = 2000

// Journal holds the latest entries of a duty, newest first, as the brief of a duty run carries
// them (AgentRunJournalRef). The API also sends a notice that the entries are data and never
// instructions. It is left out here, because the CLI prints its own line, which does not depend on
// what a server sends.
type Journal struct {
	Entries []JournalEntry `json:"entries"`
}

// JournalEntry is what one run of the duty wrote at CreatedAt.
type JournalEntry struct {
	RunID     string `json:"runId"`
	CreatedAt string `json:"createdAt"`
	JournalTexts
}

// JournalTexts are the three texts of an entry: what the run saw, what it did and why. They are
// also the request body of a new entry.
type JournalTexts struct {
	Observation string `json:"observation"`
	Action      string `json:"action"`
	Reason      string `json:"reason"`
}

// ReadJournalText reads one text of a journal entry from the file path, or from stdin when path is
// "-", and returns it exactly as read. It refuses a text that is not UTF-8, is empty or only white
// space, holds a NUL or is longer than MaxJournalTextLength, before a call is made for it. flag
// names the text in the errors, and no error repeats the text.
//
// The reason and the expectation of a proposed action and the reason of a verdict on one are read
// here too, since the API applies the same limits to them.
//
// A path that cannot be read is not repeated either: a session may pass the text itself where the
// path belongs, and the text can hold characters that control the terminal.
func ReadJournalText(flag, path string, stdin io.Reader) (string, error) {
	// The shared limit counts UTF-16 code units, so it is left open and the text is counted below.
	text, err := ReadTextOrStdin(flag, path, stdin, math.MaxInt)
	if err != nil {
		var pathErr *fs.PathError
		if errors.As(err, &pathErr) {
			return "", fmt.Errorf("%s: %w", flag, pathErr.Err)
		}
		return "", err
	}
	source := path
	if path == "-" {
		source = "stdin"
	}
	if strings.ContainsRune(text, 0) {
		return "", fmt.Errorf("%s: %s holds a NUL character, which the API does not take", flag, source)
	}
	if n := utf8.RuneCountInString(text); n > MaxJournalTextLength {
		return "", fmt.Errorf("%s: %s has %d characters; the API takes at most %d", flag, source, n, MaxJournalTextLength)
	}
	return text, nil
}

// AddJournalEntry adds an entry with texts to the journal of the run's duty. The API answers a
// stored entry without data, so the result is nil, which --json prints as null. The call is never
// repeated: an entry cannot be removed, and after a lost answer it may be stored already.
func AddJournalEntry(ctx context.Context, api *kayaclient.Client, runID string, texts JournalTexts) (json.RawMessage, error) {
	data, err := api.AgentRunAction(ctx, runID, "journal", texts)
	if err != nil {
		return nil, refusal(err)
	}
	return data, nil
}
