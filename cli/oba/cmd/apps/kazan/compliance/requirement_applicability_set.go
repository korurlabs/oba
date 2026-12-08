package compliance

import (
	"encoding/json"
	"fmt"
	"io"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newRequirementApplicabilityCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "applicability",
		Short: "Set whether a requirement applies to the organization",
	}
	cmd.AddCommand(newRequirementApplicabilitySetCmd())
	return cmd
}

const applicabilitySetHelp = `Records whether a requirement applies to the organization from one JSON object on stdin. The
keys are the API's field names and the values go to the API unchanged; a key the API does not
know is refused before anything is sent. "applicable" is required. "justification" is the reason
for inclusion of an applicable requirement, which is optional, or the justification of an
exclusion, which the API requires (ISO/IEC 27001 6.1.3 d). Leaving it out of an inclusion clears
the one stored. Only an owner or admin may change it.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance requirement applicability set A.7.5 <<'EOF'
  {"applicable": false, "justification": "No own premises; all staff work remotely."}
  EOF
  oba kazan compliance requirement applicability set A.8.13 <<'EOF'
  {"applicable": true, "justification": "Customer data must survive the loss of a region."}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance requirement applicability set A.7.5 < applicability.json

` + requirementRefHelp

func newRequirementApplicabilitySetCmd() *cobra.Command {
	var framework string
	cmd := &cobra.Command{
		Use:   "set <code|key|id> [--framework <key>] < applicability.json",
		Short: "Set whether a requirement applies, with the reason, from one JSON object on stdin",
		Long:  applicabilitySetHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if err := compliance.CheckRequirementRef(args[0]); err != nil {
				return err
			}
			in, err := applicabilityStdin(cmd)
			if err != nil {
				return err
			}
			data, err := terminal.ReadStdin(in)
			if err != nil {
				return err
			}
			obj, err := terminal.ParseObject(data)
			if err != nil {
				return err
			}
			if err := checkApplicable(obj); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			fields, err := compliance.LoadApplicabilityFields(c)
			if err != nil {
				return err
			}
			r, err := compliance.SetApplicability(c, fields, args[0], framework, data, obj)
			if err != nil {
				return err
			}
			line := fmt.Sprintf("Requirement %s: applicable %s", compliance.RequirementLabel(r.ComplianceRequirementListItem), compliance.YesNo(r.Applicable))
			if r.Justification != nil && *r.Justification != "" {
				line += fmt.Sprintf(" (%s: %s)", compliance.JustificationLabel(r.Applicable), guardrail.OneLine(*r.Justification))
			}
			_, _ = fmt.Fprintln(cmd.OutOrStdout(), line)
			return nil
		},
	}
	cmd.Flags().StringVar(&framework, "framework", "", frameworkFlagHelp)
	cmd.SetHelpFunc(applicabilityFieldHelp)
	return cmd
}

// checkApplicable refuses an object without "applicable" as true or false before anything is sent.
// The API reads the flag as a required boolean, so a missing or null one would only come back as its
// validation error after the requirement lookup; false is a real answer and is always sent.
func checkApplicable(obj map[string]json.RawMessage) error {
	value, ok := obj[applicableField]
	if ok {
		text := strings.TrimSpace(string(value))
		if text == "true" || text == "false" {
			return nil
		}
	}
	return fmt.Errorf("%q is required: true or false", applicableField)
}

// applicableField is the key of the required flag in the applicability object.
const applicableField = "applicable"

// applicabilityStdin returns the input of applicability set. A terminal on stdin means nothing was
// piped in, so the command fails at once instead of waiting for typed input.
func applicabilityStdin(cmd *cobra.Command) (io.Reader, error) {
	if stdinIsTerminal() {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as 'oba kazan compliance requirement applicability %s --help' shows", cmd.Name())
	}
	return cmd.InOrStdin(), nil
}

// applicabilityFieldHelp appends the live fields of the applicability request to the help of
// applicability set, the required ones marked. Without the API it prints the usage and the reason,
// and still succeeds.
func applicabilityFieldHelp(cmd *cobra.Command, args []string) {
	section := "Fields unavailable: "
	if c, err := session.UserClient(); err != nil {
		section += err.Error() + "."
	} else {
		section = compliance.ApplicabilityFieldSection(c)
	}
	cmd.Long = applicabilitySetHelp + "\n\n" + section
	cmd.Root().HelpFunc()(cmd, args)
}
