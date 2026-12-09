package playbook

import (
	"fmt"
	"strings"
	"unicode/utf8"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// The limits of a playbook write, as the API checks them; the CLI checks them first, so that a
// wrong value fails before any call.
const (
	maxTitleLength       = 255
	maxDescriptionLength = 20000
	maxConditionLength   = 2000
	maxEntries           = 20
)

const entriesHelp = `Each runbook is a pair of flags: --runbook names it (a runbook key, such as KRBK-01, or its
id) and --when says, in plain text, when the agent runs it. The first --runbook goes with the
first --when, the second with the second, and so on; the pairs are the playbook's runbooks in
order. A playbook has 1 to 20 of them, each runbook at most once. A runbook key resolves to
exactly one runbook of the organization through the exact key filter, or exits 2 before anything
is written.`

// entryFlags holds the --runbook and --when values of create and update.
type entryFlags struct {
	runbooks, conditions []string
}

// add adds --runbook and --when to cmd.
func (e *entryFlags) add(cmd *cobra.Command) {
	f := cmd.Flags()
	f.StringArrayVar(&e.runbooks, "runbook", nil, "runbook key, such as KRBK-01, or id; repeat it, one per runbook, in order")
	f.StringArrayVar(&e.conditions, "when", nil, "when the agent runs the runbook of the same position; one per --runbook")
}

// given reports whether any --runbook or --when was given.
func (e entryFlags) given() bool {
	return len(e.runbooks) > 0 || len(e.conditions) > 0
}

// check refuses, before any call, pairs that do not match up, too many, a runbook that is neither
// an id nor a key, a runbook named twice, and a blank or too long condition.
func (e entryFlags) check() error {
	if len(e.runbooks) != len(e.conditions) {
		return fmt.Errorf("every --runbook needs its --when: got %d --runbook and %d --when", len(e.runbooks), len(e.conditions))
	}
	if len(e.runbooks) == 0 {
		return fmt.Errorf("a playbook needs at least one runbook: give --runbook KRBK-01 --when \"...\"")
	}
	if len(e.runbooks) > maxEntries {
		return fmt.Errorf("a playbook has at most %d runbooks, got %d", maxEntries, len(e.runbooks))
	}
	seen := make(map[string]int, len(e.runbooks))
	for i, ref := range e.runbooks {
		name, err := runbookRef(ref)
		if err != nil {
			return fmt.Errorf("--runbook %d: %w", i+1, err)
		}
		if first, ok := seen[name]; ok {
			return fmt.Errorf("runbook %s is given twice (--runbook %d and %d); a playbook lists each runbook once",
				strings.TrimSpace(ref), first, i+1)
		}
		seen[name] = i + 1
		condition := strings.TrimSpace(e.conditions[i])
		if condition == "" {
			return fmt.Errorf("--when %d is blank: say when the agent runs %s", i+1, strings.TrimSpace(ref))
		}
		if n := utf8.RuneCountInString(condition); n > maxConditionLength {
			return fmt.Errorf("--when %d must be at most %d characters, got %d", i+1, maxConditionLength, n)
		}
	}
	return nil
}

// runbookRef is the runbook ref names, as compared for a duplicate: an id in lower case, a key as
// ParseRunbookKey returns it.
func runbookRef(ref string) (string, error) {
	ref = strings.TrimSpace(ref)
	if userinput.IsID(ref) {
		return strings.ToLower(ref), nil
	}
	return client.ParseRunbookKey(ref)
}

// resolve turns the checked pairs into the entries of the request, each runbook key resolved
// through c, an unrecorded client. A key and an id that turn out to name the same runbook are
// refused, as the API would refuse them.
func (e entryFlags) resolve(c *client.Client) ([]client.PlaybookRunbookRequest, error) {
	entries := make([]client.PlaybookRunbookRequest, len(e.runbooks))
	seen := make(map[string]int, len(e.runbooks))
	for i, ref := range e.runbooks {
		ref = strings.TrimSpace(ref)
		id := ref
		if !userinput.IsID(ref) {
			found, err := c.FindRunbookByKey(ref)
			if err != nil {
				return nil, fmt.Errorf("--runbook %d: %w", i+1, err)
			}
			id = found.ID
		}
		if first, ok := seen[strings.ToLower(id)]; ok {
			return nil, fmt.Errorf("--runbook %d and %d name the same runbook %s; a playbook lists each runbook once", first, i+1, id)
		}
		seen[strings.ToLower(id)] = i + 1
		entries[i] = client.PlaybookRunbookRequest{RunbookID: id, Condition: strings.TrimSpace(e.conditions[i])}
	}
	return entries, nil
}

// checkTitle refuses a blank or too long title.
func checkTitle(title string) error {
	if strings.TrimSpace(title) == "" {
		return fmt.Errorf("--title must not be blank")
	}
	if n := utf8.RuneCountInString(title); n > maxTitleLength {
		return fmt.Errorf("--title must be at most %d characters, got %d", maxTitleLength, n)
	}
	return nil
}

// description is the description to send: nil for an empty one, which a playbook may lack.
func description(value string) (*string, error) {
	if n := utf8.RuneCountInString(value); n > maxDescriptionLength {
		return nil, fmt.Errorf("--description must be at most %d characters, got %d", maxDescriptionLength, n)
	}
	if strings.TrimSpace(value) == "" {
		return nil, nil
	}
	return &value, nil
}
