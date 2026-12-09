package playbook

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
		Short: "Delete a playbook",
		Long: "Deletes a playbook; it needs the owner or admin role. The API refuses it with KAZ_STA_042 while an " +
			"open incident or drill ticket or an alert route uses it, naming the tickets under ticketKeys and the " +
			"routed systems under alertRouteSystemKeys: point them at another playbook first. Its runbooks stay. " +
			"On a terminal it asks first, unless --yes is given.\n\n" + keyHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runDelete(cmd, args[0], yes)
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func runDelete(cmd *cobra.Command, arg string, yes bool) error {
	if _, err := client.ParsePlaybookKey(arg); err != nil {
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
		confirmed, err := confirm(cmd, fmt.Sprintf("Delete playbook %s?", label(p.Key, p.Title)))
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
	if err := c.DeletePlaybook(p.ID); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Deleted playbook %s\n", label(p.Key, p.Title))
	return nil
}
