// Package settings builds the oba ulak settings commands: read and change the key prefixes of the
// current organization.
package settings

import (
	"fmt"
	"io"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/ulak/settings"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// settingsHelp is the Long text of oba ulak settings.
const settingsHelp = `Reads and changes the key prefixes of the current organization (the one 'oba org use'
chose): the prefix the API puts before the number of each new key, one per kind of key, such as
KCTL in KCTL-07 for controls or KVE in KVE-03 for vulnerabilities.

  oba ulak settings get
  oba ulak settings update --help`

const settingsGetHelp = `Prints the prefix of every kind of key of the current organization as a KIND, PREFIX table;
with --json only the API data. A kind the organization never set shows its default. Any member
may read them.

  oba ulak settings get`

const settingsUpdateHelp = `Sets key prefixes of the current organization from one JSON object on stdin that maps a kind to
its new prefix. The kinds are the ones 'oba ulak settings get' lists, typed exactly as listed.
Only the given kinds change; existing keys keep theirs, and each number keeps counting across
prefixes. A prefix reaches the API as given, so the API checks it: 2 to 10 upper-case letters
and digits, starting with a letter. An unknown kind is refused before anything is sent, and
when every kind already has its prefix nothing is sent. It needs the ADMIN role in the
organization.

  echo '{"POLICY":"KPOL"}' | oba ulak settings update

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba ulak settings update <<'EOF'
  {"VULNERABILITY": "KSE", "RISK": "RSK"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba ulak settings update < prefixes.json`

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds "oba ulak settings" with its get and update commands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "settings",
		Short: "Read and change the key prefixes of the current organization",
		Long:  settingsHelp,
	}

	getCmd := &cobra.Command{
		Use:   "get",
		Short: "Print the prefix of every kind of key of the current organization",
		Long:  settingsGetHelp,
		Args:  cobra.NoArgs,
		RunE:  runSettingsGet,
	}

	updateCmd := &cobra.Command{
		Use:   "update",
		Short: "Set key prefixes from one JSON object of kind to prefix on stdin; only the given kinds change",
		Long:  settingsUpdateHelp,
		Args:  cobra.NoArgs,
		RunE:  runSettingsUpdate,
	}

	cmd.AddCommand(getCmd, updateCmd)
	return cmd
}

func runSettingsGet(cmd *cobra.Command, _ []string) error {
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	prefixes, err := settings.Get(c)
	if err != nil {
		return err
	}
	return settings.Print(cmd.OutOrStdout(), prefixes)
}

// runSettingsUpdate sets the given key prefixes. The organization name is read before the
// update, so that with --json the update's data stays the result of the run.
func runSettingsUpdate(cmd *cobra.Command, _ []string) error {
	in, err := settingsStdin(cmd)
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
	result, sent, err := settings.Update(c, given)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !sent {
		_, _ = fmt.Fprintln(out, "Nothing to update: the key prefixes already have these values.")
		return nil
	}
	_, _ = fmt.Fprintf(out, "Updated the key prefixes of %s\n", guardrail.OneLine(orgName))
	return settings.Print(out, result)
}

// settingsStdin returns the input of update. A terminal on stdin means nothing was piped in, so
// the command fails at once instead of waiting for typed input.
func settingsStdin(cmd *cobra.Command) (io.Reader, error) {
	if stdinIsTerminal() {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as 'oba ulak settings %s --help' shows", cmd.Name())
	}
	return cmd.InOrStdin(), nil
}
