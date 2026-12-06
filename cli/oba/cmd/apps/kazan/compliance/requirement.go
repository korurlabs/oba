package compliance

import (
	"encoding/json"
	"fmt"
	"io"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const requirementRefHelp = "A requirement is named by its id, its key (such as ISO27001:2022/A.8.13) or its code " +
	"(such as A.8.13), matched exactly with case ignored and never in part: A.8.1 never finds A.8.13. --framework " +
	"narrows the lookup to one framework, so that a code several frameworks share names one requirement; an " +
	"ambiguous code is refused with the candidates' ids."

const frameworkFlagHelp = "look the requirement up only in the framework with exactly this key, such as ISO27001:2022"

func newRequirementCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "requirement",
		Short: "List the Statement of Applicability and set whether a requirement applies",
		Long: "A requirement is one control of a framework, such as A.8.13 of ISO/IEC 27001 Annex A. Each row of the " +
			"Statement of Applicability shows whether it applies to the organization, the status derived from its " +
			"linked controls and those controls. A requirement applies until it is set otherwise.\n\n" + requirementRefHelp,
	}
	cmd.AddCommand(newRequirementListCmd(), newRequirementGetCmd(), newRequirementApplicabilityCmd())
	return cmd
}

func newRequirementListCmd() *cobra.Command {
	var framework, search string
	var applicable bool
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the Statement of Applicability",
		Long: "Lists the requirements with their applicability, derived status (IMPLEMENTED, " +
			"PARTIALLY_IMPLEMENTED, NOT_IMPLEMENTED or NOT_APPLICABLE), linked control keys and justification (the " +
			"reason for inclusion of an applicable requirement, the reason for exclusion of another), by framework key, then " +
			"code. --framework lists one framework, named by its exact key with case ignored. --search matches part of the " +
			"code or the title, case ignored; --applicable lists only the applicable requirements, --applicable=false only the excluded ones.\n\n" +
			"  oba kazan compliance requirement list\n" +
			"  oba kazan compliance requirement list --framework ISO27001:2022\n" +
			"  oba kazan compliance requirement list --search backup\n" +
			"  oba kazan compliance requirement list --applicable=false --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			filter := compliance.RequirementFilter{FrameworkKey: framework, Search: search}
			if cmd.Flags().Changed("applicable") {
				filter.Applicable = &applicable
			}
			query, err := filter.Query()
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			requirements, err := compliance.ListRequirements(c, query)
			if err != nil {
				return err
			}
			return compliance.PrintRequirements(cmd.OutOrStdout(), requirements)
		},
	}
	cmd.Flags().StringVar(&framework, "framework", "", "list only the requirements of the framework with exactly this key, such as ISO27001:2022")
	cmd.Flags().StringVar(&search, "search", "", "list the requirements whose code or title contains this text, case ignored")
	cmd.Flags().BoolVar(&applicable, "applicable", false, "list only applicable requirements; --applicable=false lists only excluded ones")
	return cmd
}

func newRequirementGetCmd() *cobra.Command {
	var framework string
	cmd := &cobra.Command{
		Use:   "get <code|key|id> [--framework <key>]",
		Short: "Show a requirement with its controls, what it asks and what it means in practice",
		Long: "Shows one requirement: code, title, theme, applicability with its reason for inclusion or the " +
			"justification of its exclusion, status, the linked " +
			"controls with their outcomes, what it asks and what it means in practice (both in Korur's own " +
			"words). A requirement that is not found exits 2.\n\n" +
			"  oba kazan compliance requirement get A.8.13\n" +
			"  oba kazan compliance requirement get A.8.13 --json\n\n" + requirementRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			r, err := compliance.ResolveRequirement(c, args[0], framework)
			if err != nil {
				return err
			}
			// The requirement comes from a list read kept out of --json, so its row is the result.
			if err := jsonresult.Set(r.Raw); err != nil {
				return err
			}
			compliance.PrintRequirement(cmd.OutOrStdout(), r)
			return nil
		},
	}
	cmd.Flags().StringVar(&framework, "framework", "", frameworkFlagHelp)
	return cmd
}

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
