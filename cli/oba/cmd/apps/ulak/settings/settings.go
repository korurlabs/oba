// Package settings builds the oba ulak settings commands: read and change the settings each app
// keeps for the current organization.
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
var settingsHelp = `Reads and changes the settings each app keeps for the current organization (the one
'oba org use' chose), such as the key prefix of Kazan's vulnerabilities. The app is named
exactly as listed. Supported apps: ` + settings.SupportedNames() + `.

  oba ulak settings get kazan
  oba ulak settings update kazan --help   # the fields, read from the live API`

var settingsGetHelp = `Prints the settings an app keeps for the current organization as a KEY, VALUE table; with
--json only the API data. Any member who may open the app may read them. Supported apps: ` + settings.SupportedNames() + `.

  oba ulak settings get kazan`

var settingsUpdateHelp = `Updates the settings an app keeps for the current organization from one JSON object on stdin.
Only the given keys change: the command reads the settings, lays the keys over their current
values and sends every field back, since the API replaces them all. The values reach the API as
given, so the API checks them. A key the API does not know is refused before anything is sent,
and when every key already has its value nothing is sent. It needs the ADMIN role in the
organization. Supported apps: ` + settings.SupportedNames() + `.

  echo '{"vulnerabilityKeyPrefix":"KVE"}' | oba ulak settings update kazan

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba ulak settings update kazan <<'EOF'
  {"vulnerabilityKeyPrefix": "KSE"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba ulak settings update kazan < patch.json`

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds "oba ulak settings" with its get and update commands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "settings",
		Short: "Read and change the settings of each app for the current organization",
		Long:  settingsHelp,
	}

	getCmd := &cobra.Command{
		Use:   "get <app>",
		Short: "Print the settings an app keeps for the current organization",
		Long:  settingsGetHelp,
		Args:  cobra.ExactArgs(1),
		RunE:  runSettingsGet,
	}

	updateCmd := &cobra.Command{
		Use:   "update <app>",
		Short: "Update an app's settings from one JSON object on stdin; only the given keys change",
		Long:  settingsUpdateHelp,
		Args:  cobra.ExactArgs(1),
		RunE:  runSettingsUpdate,
	}
	updateCmd.SetHelpFunc(settingsFieldHelp(settingsUpdateHelp))

	cmd.AddCommand(getCmd, updateCmd)
	return cmd
}

func runSettingsGet(cmd *cobra.Command, args []string) error {
	app, err := settings.Lookup(args[0])
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	values, err := settings.Get(c, app)
	if err != nil {
		return err
	}
	return settings.Print(cmd.OutOrStdout(), values)
}

// runSettingsUpdate changes the given keys of an app's settings. The organization name is read
// before the update, so that with --json the update's data stays the result of the run.
func runSettingsUpdate(cmd *cobra.Command, args []string) error {
	app, err := settings.Lookup(args[0])
	if err != nil {
		return err
	}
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
	result, sent, err := settings.Update(c, app, given)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !sent {
		_, _ = fmt.Fprintf(out, "Nothing to update: %s settings already have these values.\n", app.Name)
		return nil
	}
	_, _ = fmt.Fprintf(out, "Updated %s settings of %s\n", app.Name, guardrail.OneLine(orgName))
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

// settingsFieldHelp returns a help function that appends the live update fields of every
// supported app to the command's help. Without the API it prints the usage and the reason, and
// still succeeds.
func settingsFieldHelp(intro string) func(*cobra.Command, []string) {
	return func(cmd *cobra.Command, args []string) {
		section := "Fields unavailable: "
		if apiURL, err := session.APIURL(); err != nil {
			section += err.Error() + "."
		} else {
			section = settings.FieldSection(apiURL)
		}
		cmd.Long = intro + "\n\n" + section
		cmd.Root().HelpFunc()(cmd, args)
	}
}
