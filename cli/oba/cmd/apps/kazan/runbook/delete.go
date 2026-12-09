package runbook

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <key>",
		Short: "Delete a runbook",
		Long: "Deletes a runbook; it needs the owner or admin role. The API refuses it with KAZ_STA_040, naming " +
			"the tickets, vulnerabilities and playbooks under ticketKeys, vulnerabilityKeys and playbookKeys, while " +
			"an open drill ticket, a vulnerability or a playbook uses it: point them at another runbook first. On a " +
			"terminal it asks first, unless --yes is given.\n\n" + keyHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runDelete(cmd, args[0], yes)
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func runDelete(cmd *cobra.Command, arg string, yes bool) error {
	if _, err := client.ParseRunbookKey(arg); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	p, err := resolve(c, arg)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !yes && interactive() {
		confirmed, err := confirm(cmd, fmt.Sprintf("Delete runbook %s?", label(p.Key, p.Title)))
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
	if err := c.DeleteRunbook(p.ID); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Deleted runbook %s\n", label(p.Key, p.Title))
	return nil
}
