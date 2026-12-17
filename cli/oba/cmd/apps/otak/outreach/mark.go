package outreach

import (
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/outreach"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const outreachMarkHelp = `Marks one or more outreaches as a test (--test) or as a real reach-out (--real), in any
status: DRAFT, SENT and FAILED alike. Only the purpose changes; a SENT outreach keeps its title,
contact and mail. Give exactly one of --test and --real. The outreaches are marked in the order
given, one line each, and the run stops at the first error; the ones before it stay marked.
Only an admin or owner of the organization may mark. With --json, the output is the array of
the outreaches marked.

  oba otak outreach list --search test
  oba otak outreach mark <outreachId> <outreachId> --test
  oba otak outreach mark <outreachId> --real`

func newMarkCmd() *cobra.Command {
	var markTest, markReal bool
	cmd := &cobra.Command{
		Use:   "mark <outreachId>...",
		Short: "Mark outreaches as test or real; needs the ADMIN role",
		Long:  outreachMarkHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			purpose := client.OutreachPurposeReal
			if markTest {
				purpose = client.OutreachPurposeTest
			}
			return runOutreachMark(cmd, args, purpose)
		},
	}
	cmd.Flags().BoolVar(&markTest, "test", false, "mark the outreaches as a test")
	cmd.Flags().BoolVar(&markReal, "real", false, "mark the outreaches as a real reach-out")
	cmd.MarkFlagsMutuallyExclusive("test", "real")
	cmd.MarkFlagsOneRequired("test", "real")
	return cmd
}

func runOutreachMark(cmd *cobra.Command, ids []string, purpose string) error {
	trimmed := make([]string, 0, len(ids))
	for _, id := range ids {
		id = strings.TrimSpace(id)
		if id == "" {
			return errors.New("an outreach id is empty")
		}
		trimmed = append(trimmed, id)
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	// Every mark is a write, so --json shows all of them, also those done before a failure.
	jsonout.CollectWrites()
	jsonout.KeepOnFailure()
	out := cmd.OutOrStdout()
	for _, id := range trimmed {
		marked, err := outreach.Mark(c, id, purpose)
		if err != nil {
			return fmt.Errorf("failed to mark outreach %s: %w", id, err)
		}
		_, _ = fmt.Fprintln(out, outreach.MarkedLine(marked))
	}
	return nil
}
