package playbook

import (
	"encoding/json"
	"fmt"
	"reflect"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const updateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value. It
needs the owner or admin role. The command reads the playbook, lays the keys over its current
values and sends every field back with the version it read, since the API replaces them all.
steps, when given, is the whole new list of steps. null clears the description; title and steps
cannot be cleared. A key the API does not know, in the playbook or in a step, is refused before
anything is sent, and when every key already has its value nothing is sent. A playbook changed by
someone else between the read and the write is refused with KAZ_STA_037; run the command again.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan playbook update KPBK-01 <<'EOF'
  {"title": "Restore production database to a scratch server", "description": null}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan playbook update KPBK-01 < patch.json

` + keyHelp

func newUpdateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "update <key>",
		Short: "Change the given fields of a playbook from one JSON object on stdin",
		Long:  updateHelp,
		Args:  cobra.ExactArgs(1),
		RunE:  runUpdate,
	}
	cmd.SetHelpFunc(fieldHelp(updateHelp, updateSchema, false))
	return cmd
}

// runUpdate changes the given keys of one playbook. The lookup by key stays out of --json; the
// read of the detail and the write are recorded, so the result is the playbook as updated, or as
// read when nothing was sent.
func runUpdate(cmd *cobra.Command, args []string) error {
	if _, err := client.ParsePlaybookKey(args[0]); err != nil {
		return err
	}
	in, err := jsonStdin(cmd)
	if err != nil {
		return err
	}
	given, err := terminal.ReadStdinObject(in)
	if err != nil {
		return err
	}
	if len(given) == 0 {
		return terminal.ErrNothingToUpdate
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := loadFields(c, updateSchema)
	if err != nil {
		return err
	}
	if err := fields.checkKeys(given); err != nil {
		return err
	}
	row, err := resolve(c, args[0])
	if err != nil {
		return err
	}
	current, err := c.GetPlaybook(row.ID)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !changes(current, given) {
		_, _ = fmt.Fprintf(out, "Nothing to update: %s already has these values.\n", label(current.Key, current.Title))
		return nil
	}
	body, err := mergeUpdate(current, given, fields.body)
	if err != nil {
		return err
	}
	updated, err := c.UpdatePlaybook(current.ID, body)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Updated playbook %s\n", label(updated.Key, updated.Title))
	return nil
}

// changes reports whether any given key differs from the playbook's current value. Values are
// compared as decoded JSON, so spacing and key order do not count as a change, nor do step ids.
func changes(current client.Playbook, given map[string]json.RawMessage) bool {
	for key, value := range given {
		old, ok := current.Values[key]
		if key == fieldSteps {
			old, value = withoutStepIDs(old), withoutStepIDs(value)
		}
		if !ok || !sameJSON(old, value) {
			return true
		}
	}
	return false
}

func sameJSON(a, b json.RawMessage) bool {
	var left, right any
	if json.Unmarshal(a, &left) != nil || json.Unmarshal(b, &right) != nil {
		return false
	}
	return reflect.DeepEqual(left, right)
}

// mergeUpdate builds the PUT body: every request field with its current value and the given keys
// laid over it, the version included, so the write is checked against the read. Steps go without
// their ids, which the request does not take. A field the playbook as read does not carry, and
// that was not given, is refused: the PUT would clear it without the user asking.
func mergeUpdate(current client.Playbook, given map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, error) {
	body := make(map[string]json.RawMessage, len(fields))
	for _, field := range fields {
		if value, ok := given[field.Name]; ok {
			body[field.Name] = value
			continue
		}
		value, ok := current.Values[field.Name]
		if !ok {
			return nil, fmt.Errorf("cannot keep field %q: the playbook as read has no such field; give its value", field.Name)
		}
		body[field.Name] = value
	}
	if steps, ok := body[fieldSteps]; ok {
		body[fieldSteps] = withoutStepIDs(steps)
	}
	return body, nil
}
