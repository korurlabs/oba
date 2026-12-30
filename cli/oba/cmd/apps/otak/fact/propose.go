package fact

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/fact"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const proposeHelp = `Proposes a version of a fact, under a new or a known key, from one JSON object on stdin. It counts
for nothing until a person approves it. A key the API does not know is refused before the proposal
is sent. ownerUserId is the id of an active person with Otak access; an agent takes it from its
task and never invents one. Pass the object as a quoted heredoc, which the shell does not expand:

  oba otak fact propose <<'EOF'
  {"key": "SAMPLE-KEY-A", "text": "Sample text", "source": "Sample source",
   "endDate": "2027-12-31", "visibility": "INTERNAL", "ownerUserId": "<userId>"}
  EOF`

func newProposeCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "propose",
		Short: "Propose a version of a fact from one JSON object on stdin",
		Long:  proposeHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if stdinIsTerminal() {
				return errors.New("no JSON on stdin; pass one JSON object, as 'oba otak fact propose --help' shows")
			}
			data, err := terminal.ReadStdin(cmd.InOrStdin())
			if err != nil {
				return err
			}
			obj, err := terminal.ParseObject(data)
			if err != nil {
				return err
			}
			c, err := connectAgentSession(cmd.ErrOrStderr())
			if err != nil {
				return err
			}
			fields, err := fact.LoadFields(c)
			if err != nil {
				return err
			}
			version, err := fact.Propose(c, fields, data, obj)
			if err != nil {
				return err
			}
			out := cmd.OutOrStdout()
			_, _ = fmt.Fprintf(out, "Proposed fact %s version %d\n", guardrail.OneLine(version.Key), version.VersionNumber)
			fact.PrintVersion(out, version)
			_, _ = fmt.Fprintf(out, "It holds only after a person approves it: oba otak fact approve %s\n", guardrail.OneLine(version.ID))
			return nil
		},
	}
	cmd.SetHelpFunc(proposeFieldHelp)
	return cmd
}

// proposeFieldHelp prints the help with the live request fields, or without the API the reason.
func proposeFieldHelp(cmd *cobra.Command, args []string) {
	connect := session.UserClient
	if machine.Cloud() {
		connect = func() (*client.Client, error) { return connectAgentSession(cmd.ErrOrStderr()) }
	}
	section := "Fields unavailable: "
	if c, err := connect(); err != nil {
		section += err.Error() + "."
	} else {
		section = fact.FieldSection(c)
	}
	cmd.Long = proposeHelp + "\n\n" + section
	cmd.Root().HelpFunc()(cmd, args)
}
