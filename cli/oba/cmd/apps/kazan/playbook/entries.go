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
	maxRunbooks          = 20
)

const runbooksHelp = `Each --runbook names one runbook of the playbook: a runbook key, such as KRBK-01, or its id.
Repeat it for every runbook; a playbook has 1 to 20 of them, each at most once. The runbooks are a
set: the order they are given in is not kept. The agent working the ticket decides which of them
apply and in what order, from the incident, the playbook's description (which carries any
guidance, such as "contain first") and each runbook's description. A runbook key resolves to
exactly one runbook of the organization through the exact key filter, or exits 2 before anything
is written.`

// runbookFlags holds the --runbook values of create and update.
type runbookFlags struct {
	refs []string
}

// add adds --runbook to cmd.
func (r *runbookFlags) add(cmd *cobra.Command) {
	cmd.Flags().StringArrayVar(&r.refs, "runbook", nil, "runbook key, such as KRBK-01, or id; repeat it, once per runbook")
}

// given reports whether any --runbook was given.
func (r runbookFlags) given() bool {
	return len(r.refs) > 0
}

// check refuses, before any call, no runbook, too many, a runbook that is neither an id nor a key,
// and a runbook named twice.
func (r runbookFlags) check() error {
	if len(r.refs) == 0 {
		return fmt.Errorf("a playbook needs at least one runbook: give --runbook KRBK-01")
	}
	if len(r.refs) > maxRunbooks {
		return fmt.Errorf("a playbook has at most %d runbooks, got %d", maxRunbooks, len(r.refs))
	}
	seen := make(map[string]int, len(r.refs))
	for i, ref := range r.refs {
		name, err := runbookRef(ref)
		if err != nil {
			return fmt.Errorf("--runbook %d: %w", i+1, err)
		}
		if first, ok := seen[name]; ok {
			return fmt.Errorf("runbook %s is given twice (--runbook %d and %d); a playbook lists each runbook once",
				strings.TrimSpace(ref), first, i+1)
		}
		seen[name] = i + 1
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

// resolve turns the checked refs into the runbook ids of the request, each runbook key resolved
// through c, an unrecorded client. A key and an id that turn out to name the same runbook are
// refused, as the API would refuse them.
func (r runbookFlags) resolve(c *client.Client) ([]string, error) {
	ids := make([]string, len(r.refs))
	seen := make(map[string]int, len(r.refs))
	for i, ref := range r.refs {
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
		ids[i] = id
	}
	return ids, nil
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
