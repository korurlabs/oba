package compliance

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <control>",
		Short: "Delete a control",
		Long: "Deletes a control for good and recalculates the score without it. On a terminal it asks first, " +
			"unless --yes is given.\n\n" + controlRefHelp,
		RunE: func(cmd *cobra.Command, args []string) error {
			return runControlDelete(cmd, args, yes)
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func runControlDelete(cmd *cobra.Command, args []string, yes bool) error {
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	ch, err := compliance.ResolveControl(c, controlArg(args))
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !yes && interactive() {
		confirmed, err := confirm(cmd, fmt.Sprintf("Delete control %s?", compliance.Label(ch.Key, ch.Name, ch.ID)))
		if err != nil {
			return err
		}
		if !confirmed {
			// The lookup before the question is not the result of a cancelled run.
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	if err := compliance.DeleteControl(c, ch); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Deleted control %s\n", compliance.Label(ch.Key, ch.Name, ch.ID))
	return nil
}
