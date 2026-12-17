package playbook

import (
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// The request field of the controls a playbook implements. Every write sends the set whole, so an
// empty list stands for none.
const (
	fieldControlIDs = "controlIds"
	// maxControls is the most controls one playbook may name, as the API checks it.
	maxControls = 50
)

const controlsHelp = `Each --control names one control the playbook implements: a control key, such as KCTL-07, or
its id. Repeat it, once per control; a playbook has at most 50. A key resolves to exactly one
control of the organization through the exact key filter, or exits 2 before anything is written;
a name is not accepted. The assets a playbook covers are not given here: they are the assets of
its runbooks.`

// controlFlags holds --control of create and update, and --clear-controls of update.
type controlFlags struct {
	refs  []string
	clear bool
}

// add adds --control to cmd, and --clear-controls when withClear is set.
func (f *controlFlags) add(cmd *cobra.Command, withClear bool) {
	flags := cmd.Flags()
	flags.StringArrayVar(&f.refs, "control", nil, "control the playbook implements: its key, such as KCTL-07, or id; repeat it, once per control")
	if withClear {
		flags.BoolVar(&f.clear, "clear-controls", false, "unlink every control of the playbook")
	}
}

// sets reports whether the flags give the whole new set of controls.
func (f controlFlags) sets() bool { return len(f.refs) > 0 || f.clear }

// check refuses, before any call, --control together with --clear-controls, too many controls and
// a blank value.
func (f controlFlags) check() error {
	if f.clear && len(f.refs) > 0 {
		return errors.New("--control and --clear-controls exclude each other")
	}
	if len(f.refs) > maxControls {
		return fmt.Errorf("a playbook has at most %d controls, got %d", maxControls, len(f.refs))
	}
	for i, ref := range f.refs {
		if strings.TrimSpace(ref) == "" {
			return fmt.Errorf("--control %d is blank; give a key or an id", i+1)
		}
	}
	return nil
}

// resolve turns the flags into the control ids of the request, each key or id resolved to exactly
// one control through c; the lookups stay out of --json. --clear-controls and no --control give an
// empty set.
func (f controlFlags) resolve(c *client.Client) ([]string, error) {
	ids := make([]string, 0, len(f.refs))
	for i, ref := range f.refs {
		row, err := compliance.ResolveControlByKeyOrID(c, ref)
		if err != nil {
			return nil, fmt.Errorf("--control %d: %w", i+1, err)
		}
		ids = append(ids, row.ID)
	}
	return controlSet(ids), nil
}

// storedControls is the ids of the controls of the playbook as read, so that an update that names
// no controls sends them back instead of clearing them.
func storedControls(p client.Playbook) []string {
	ids := make([]string, len(p.Controls))
	for i, ct := range p.Controls {
		ids[i] = ct.ID
	}
	return controlSet(ids)
}

// controlSet is ids in lower case, sorted and each once, never nil, so that the same set compares
// equal whatever order it was given or read in and an empty set goes out as [].
func controlSet(ids []string) []string {
	seen := make(map[string]bool, len(ids))
	unique := make([]string, 0, len(ids))
	for _, id := range ids {
		lower := strings.ToLower(id)
		if !seen[lower] {
			seen[lower] = true
			unique = append(unique, lower)
		}
	}
	sort.Strings(unique)
	return unique
}

// explainControlRefusal names the controls the API refused to link, so that the user sees which
// values to fix. Any other error is returned as it is.
func explainControlRefusal(err error) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) || apiErr.Code != client.CodePlaybookControlNotFound {
		return err
	}
	return fmt.Errorf("not saved: no control of this organization has the id %s; find the controls with "+
		"'oba kazan compliance control list': %w", refusedIDs(apiErr), err)
}

// refusedIDs is the ids the controlIds error value of apiErr names, joined by commas, or "unknown"
// when the API named none.
func refusedIDs(apiErr *client.APIError) string {
	raw := apiErr.Fields[fieldControlIDs]
	var ids []string
	if json.Unmarshal([]byte(raw), &ids) == nil && len(ids) > 0 {
		return guardrail.OneLine(strings.Join(ids, ", "))
	}
	if strings.TrimSpace(raw) == "" {
		return "unknown"
	}
	return guardrail.OneLine(raw)
}
