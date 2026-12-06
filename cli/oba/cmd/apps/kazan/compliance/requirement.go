package compliance

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const requirementRefHelp = "A requirement is named by its id, its key (such as ISO27001:2022/A.8.13) or its code " +
	"(such as A.8.13), matched exactly with case ignored and never in part: A.8.1 never finds A.8.13. --framework " +
	"narrows the lookup to one framework, so that a code several frameworks share names one requirement; an " +
	"ambiguous code is refused with the candidates' ids."

const frameworkFlagHelp = "look the requirement up only in the framework with exactly this key, such as ISO27001:2022"

var errApplicableRequired = errors.New("--applicable is required: --applicable=true or --applicable=false")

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
			"PARTIALLY_IMPLEMENTED, NOT_IMPLEMENTED or NOT_APPLICABLE) and linked control keys, by framework key, then " +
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
		Long: "Shows one requirement: code, title, theme, applicability and justification, status, the linked " +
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

func newRequirementApplicabilitySetCmd() *cobra.Command {
	var in compliance.ApplicabilityInput
	cmd := &cobra.Command{
		Use:   "set <code|key|id> --applicable=true|false [--justification <text>] [--framework <key>]",
		Short: "Set whether a requirement applies, with the reason for an exclusion",
		Long: "Records whether a requirement applies to the organization. Excluding one needs --justification, " +
			"checked before any call; including one needs none. Only an owner or admin may change it.\n\n" +
			"  oba kazan compliance requirement applicability set A.7.5 --applicable=false --justification \"No own premises\"\n" +
			"  oba kazan compliance requirement applicability set A.7.5 --applicable=true\n\n" + requirementRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if !cmd.Flags().Changed("applicable") {
				return errApplicableRequired
			}
			in.Requirement = args[0]
			if err := in.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			r, err := compliance.SetApplicability(c, in)
			if err != nil {
				return err
			}
			line := fmt.Sprintf("Requirement %s: applicable %s", compliance.RequirementLabel(r), compliance.YesNo(r.Applicable))
			if !r.Applicable && r.Justification != nil {
				line += fmt.Sprintf(" (%s)", *r.Justification)
			}
			_, _ = fmt.Fprintln(cmd.OutOrStdout(), line)
			return nil
		},
	}
	cmd.Flags().BoolVar(&in.Applicable, "applicable", true, "whether the requirement applies (required)")
	cmd.Flags().StringVar(&in.Justification, "justification", "", "why the requirement does not apply; required with --applicable=false")
	cmd.Flags().StringVar(&in.FrameworkKey, "framework", "", frameworkFlagHelp)
	return cmd
}
