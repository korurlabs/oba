package outreach

import (
	"bufio"
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/otak/outreach"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const outreachDeleteHelp = `Deletes outreaches for good, in any status, SENT included, with their test sends, their mail
and its attachments. Each <outreachId> is an exact id ('oba otak outreach list' lists them).
Every outreach is read first and the question names each one by title, status, contact and the
address or phone it went to; it is asked once. Without a terminal to ask on, pass --yes. The
outreaches are deleted one at a time and the run stops at the first error; the ones deleted
before it stay deleted. --json gives the outreaches deleted, also when the run stops early.
Only an admin or owner of the organization may delete.

  oba otak outreach delete <outreachId> <outreachId>
  oba otak outreach delete <outreachId> --yes`

func newDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <outreachId>...",
		Short: "Delete outreaches for good, SENT included; needs the ADMIN role",
		Long:  outreachDeleteHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runOutreachDelete(cmd, args, yes)
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func runOutreachDelete(cmd *cobra.Command, args []string, yes bool) error {
	ids, err := deleteIDs(args)
	if err != nil {
		return err
	}
	if !yes && !stdinIsTerminal() {
		return terminal.ErrDeleteNeedsYes
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	targets, err := outreach.DeleteTargets(c.Unrecorded(), ids)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !yes {
		src := cmd.InOrStdin()
		confirmed, err := terminal.Confirm(bufio.NewReader(src), src, out, outreach.DeleteQuestion(targets))
		if err != nil {
			return err
		}
		if !confirmed {
			// The reads before the question are not the result of a cancelled run.
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	deleted := make([]client.Outreach, 0, len(targets))
	for _, target := range targets {
		if err := outreach.Delete(c.Unrecorded(), target.ID); err != nil {
			if setErr := setDeleted(deleted); setErr != nil {
				return errors.Join(err, setErr)
			}
			return fmt.Errorf("stopped at outreach %s after %d of %d deleted: %w", target.ID, len(deleted), len(targets), err)
		}
		deleted = append(deleted, target)
		_, _ = fmt.Fprintln(out, outreach.DeletedLine(target))
	}
	return setDeleted(deleted)
}

// deleteIDs trims the ids and refuses, before any call, an empty one and one given twice (the
// second delete would find it gone). An id is a UUID, so the same id in another case counts as
// given twice.
func deleteIDs(args []string) ([]string, error) {
	ids := make([]string, 0, len(args))
	seen := make(map[string]bool, len(args))
	for _, arg := range args {
		id := strings.TrimSpace(arg)
		switch {
		case id == "":
			return nil, errors.New("an outreach id is empty")
		case seen[strings.ToLower(id)]:
			return nil, fmt.Errorf("outreach %s is given twice", id)
		}
		seen[strings.ToLower(id)] = true
		ids = append(ids, id)
	}
	return ids, nil
}

// setDeleted makes the outreaches deleted so far, as they were read before the delete, the
// --json result, kept when the run then fails, so that a script learns which ones are gone.
func setDeleted(deleted []client.Outreach) error {
	if !jsonout.Enabled() {
		return nil
	}
	encoded, err := json.Marshal(deleted)
	if err != nil {
		return fmt.Errorf("failed to encode the JSON output: %w", err)
	}
	return jsonresult.SetPartial(encoded)
}
