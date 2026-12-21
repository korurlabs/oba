// Package domains builds the oba ulak domains commands: read and change the e-mail rule of the
// current organization.
package domains

import (
	"fmt"
	"io"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/ulak/domains"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// domainsHelp is the Long text of oba ulak domains.
const domainsHelp = `Reads and changes the e-mail rule of the current organization (the one 'oba org use' chose):
the domains its members' e-mail addresses must be on, and how guests are treated. The API
checks the rule when someone is invited, accepts an invitation, gets a higher role or is
restored; members already in the organization keep their place. Both commands need the ADMIN
role in the organization.

  oba ulak domains get
  oba ulak domains update --help`

const domainsGetHelp = `Prints the allowed domains and the guest policy of the current organization; with --json only
the API data. "any domain" means the organization has no domain rule.

  oba ulak domains get`

const domainsUpdateHelp = `Changes the e-mail rule of the current organization from one JSON object on stdin with one or
both of these keys; a key left out keeps its current value:

  "allowedDomains": the full list of domains, such as ["fepatex.nl", "korur.com"]: lower-case,
                    at most 20; [] allows every domain. The list replaces the current one.
  "guestPolicy":    "ANY_DOMAIN" (guests may use any domain), "ALLOWED_DOMAINS" (guests too
                    need an allowed domain) or "NO_GUESTS" (no guests at all). The last two
                    need at least one allowed domain.

The values reach the API as given, so the API checks them. An unknown key is refused before
anything is sent, and when the rule already has these values nothing is sent. Members and
pending invitations outside the new rule are left as they are.

  echo '{"guestPolicy":"NO_GUESTS"}' | oba ulak domains update

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba ulak domains update <<'EOF'
  {"allowedDomains": ["fepatex.nl", "korur.com"], "guestPolicy": "ALLOWED_DOMAINS"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba ulak domains update < rule.json`

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds "oba ulak domains" with its get and update commands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "domains",
		Short: "Read and change the e-mail domains members and guests of the current organization need",
		Long:  domainsHelp,
	}

	getCmd := &cobra.Command{
		Use:   "get",
		Short: "Print the allowed e-mail domains and the guest policy of the current organization",
		Long:  domainsGetHelp,
		Args:  cobra.NoArgs,
		RunE:  runDomainsGet,
	}

	updateCmd := &cobra.Command{
		Use:   "update",
		Short: "Change the e-mail rule from one JSON object on stdin; keys left out keep their value",
		Long:  domainsUpdateHelp,
		Args:  cobra.NoArgs,
		RunE:  runDomainsUpdate,
	}

	cmd.AddCommand(getCmd, updateCmd)
	return cmd
}

func runDomainsGet(cmd *cobra.Command, _ []string) error {
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	policy, err := domains.Get(c)
	if err != nil {
		return err
	}
	return domains.Print(cmd.OutOrStdout(), policy)
}

// runDomainsUpdate changes the e-mail rule. The organization name is read before the update, so
// that with --json the update's data stays the result of the run.
func runDomainsUpdate(cmd *cobra.Command, _ []string) error {
	in, err := domainsStdin(cmd)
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
	orgName, err := session.OrganizationName(c.OrgID)
	if err != nil {
		return err
	}
	result, sent, err := domains.Update(c, given)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !sent {
		_, _ = fmt.Fprintln(out, "Nothing to update: the e-mail rule already has these values.")
		return nil
	}
	_, _ = fmt.Fprintf(out, "Updated the e-mail rule of %s\n", guardrail.OneLine(orgName))
	return domains.Print(out, result)
}

// domainsStdin returns the input of update. A terminal on stdin means nothing was piped in, so
// the command fails at once instead of waiting for typed input.
func domainsStdin(cmd *cobra.Command) (io.Reader, error) {
	if stdinIsTerminal() {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as 'oba ulak domains %s --help' shows", cmd.Name())
	}
	return cmd.InOrStdin(), nil
}
