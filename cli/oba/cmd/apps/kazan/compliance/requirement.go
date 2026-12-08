package compliance

import "github.com/spf13/cobra"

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
