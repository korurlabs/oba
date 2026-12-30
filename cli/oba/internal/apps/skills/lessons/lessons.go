// Package lessons holds what the oba skills lessons commands decide locally: the limits Skills would
// refuse, which session records a lesson, and how a lessons file is imported.
package lessons

import (
	"errors"
	"fmt"
	"net/url"
	"os"
	"slices"
	"strings"
	"unicode/utf16"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
)

const (
	maxTitle = 300
	maxBody  = 4000
	// maxSearch is the longest search Skills takes.
	maxSearch = 200
	// maxExcerpt and maxEvidenceURL are the longest excerpt and evidence URL Skills takes.
	maxExcerpt     = 2000
	maxEvidenceURL = 500
)

// Sources are the kinds of correction a lesson can come from, as Skills names them.
var Sources = []string{"PLAN_CHANGES_REQUESTED", "PR_REVIEW", "CI_FAILURE", "HUMAN_CORRECTION"}

// Evidence is the correction a lesson comes from or recurs in: its kind, its link and its own
// words, for the person who approves the lesson. Sessions never get it.
type Evidence struct {
	Source, URL, Excerpt string
}

// ReadEvidence reads the evidence that --source, --url and --excerpt-file give: all three or
// none, and none answers nil. It refuses evidence Skills would refuse before anything is sent.
func ReadEvidence(source, link, excerptFile string) (*Evidence, error) {
	source, link = strings.TrimSpace(source), strings.TrimSpace(link)
	given := 0
	for _, value := range []string{source, link, excerptFile} {
		if value != "" {
			given++
		}
	}
	if given == 0 {
		return nil, nil
	}
	if given < 3 {
		return nil, errors.New("pass --source, --url and --excerpt-file together, or none of them")
	}
	raw, err := os.ReadFile(excerptFile) // #nosec G304 -- the file the user names
	if err != nil {
		return nil, fmt.Errorf("read the excerpt: %w", err)
	}
	evidence := Evidence{Source: source, URL: link, Excerpt: strings.TrimSpace(string(raw))}
	if err := checkEvidence(evidence); err != nil {
		return nil, err
	}
	return &evidence, nil
}

// checkEvidence refuses evidence Skills would refuse. Skills also takes only a URL on github.com or on
// the host of the ticket URL template of one of the organization's repositories, which only Skills
// can check.
func checkEvidence(evidence Evidence) error {
	if !slices.Contains(Sources, evidence.Source) {
		return fmt.Errorf("--source %q is none of %s", evidence.Source, strings.Join(Sources, ", "))
	}
	if parsed, err := url.Parse(evidence.URL); err != nil || parsed.Scheme != "https" || parsed.Host == "" {
		return fmt.Errorf("--url %q is not an https URL", evidence.URL)
	}
	if size := length(evidence.URL); size > maxEvidenceURL {
		return fmt.Errorf("--url has %d characters; Skills takes at most %d", size, maxEvidenceURL)
	}
	if evidence.Excerpt == "" {
		return fmt.Errorf("the excerpt is empty; quote the correction's own words, 1 to %d characters", maxExcerpt)
	}
	if size := length(evidence.Excerpt); size > maxExcerpt {
		return fmt.Errorf("the excerpt has %d characters; Skills takes at most %d", size, maxExcerpt)
	}
	return nil
}

// length counts characters as Java counts them, the way Skills checks its limits.
func length(text string) int {
	return len(utf16.Encode([]rune(text)))
}

// CheckTitle refuses a title Skills would refuse, and one that spans lines: a title is one line of
// the derived lessons file and of the session context.
func CheckTitle(title string) error {
	if strings.TrimSpace(title) == "" {
		return fmt.Errorf("the title is empty; state the rule as a sentence, 1 to %d characters", maxTitle)
	}
	if strings.ContainsAny(title, "\r\n") {
		return fmt.Errorf("the title %q spans lines; state the rule as one sentence", title)
	}
	if size := length(title); size > maxTitle {
		return fmt.Errorf("the title has %d characters; Skills takes at most %d", size, maxTitle)
	}
	return nil
}

// CheckBody refuses a text Skills would refuse.
func CheckBody(body string) error {
	if strings.TrimSpace(body) == "" {
		return fmt.Errorf("the text is empty; say what went wrong, why, and the correct approach, 1 to %d characters", maxBody)
	}
	if size := length(body); size > maxBody {
		return fmt.Errorf("the text has %d characters; Skills takes at most %d", size, maxBody)
	}
	return nil
}

// CheckSearch refuses a search Skills would refuse.
func CheckSearch(search string) error {
	if strings.TrimSpace(search) == "" {
		return fmt.Errorf("the search is empty; name a topic, 1 to %d characters", maxSearch)
	}
	if size := length(search); size > maxSearch {
		return fmt.Errorf("the search has %d characters; Skills takes at most %d", size, maxSearch)
	}
	return nil
}

// SessionOf picks the session a lesson belongs to from the checkout's live sessions: the one of
// the Claude Code process that runs the command, else the only one that has a session id. Empty
// when neither names a session, since a guess would link the lesson to the wrong session.
func SessionOf(claudePID int, live []delivery.Session) string {
	var named []string
	for _, session := range live {
		if !delivery.ValidSessionID(session.SessionID) {
			continue
		}
		if session.PID == claudePID {
			return session.SessionID
		}
		named = append(named, session.SessionID)
	}
	if len(named) == 1 {
		return named[0]
	}
	return ""
}
