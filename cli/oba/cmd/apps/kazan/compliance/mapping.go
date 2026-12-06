package compliance

import (
	"os"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newMappingCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "mapping",
		Short: "Import the links between controls and framework requirements",
	}
	cmd.AddCommand(newMappingImportCmd())
	return cmd
}

func newMappingImportCmd() *cobra.Command {
	var framework string
	var dryRun, yes bool
	cmd := &cobra.Command{
		Use:   "import <file.csv>",
		Short: "Link controls to framework requirements from a CSV file",
		Long: "Reads a CSV file with the header control_key,iso_id,confidence and one link per line, such as " +
			"KCTL-51,A.8.13,high. Every row is checked first: a control key no control has, an id that is no " +
			"requirement of the framework, or a link already on an earlier line refuses the whole file, with every " +
			"bad row listed, before any write. Clause ids (4 to 10) are skipped with a warning, since the catalogue " +
			"holds Annex A only; a control named only on such rows is skipped too and keeps its links. confidence " +
			"is not sent.\n\n" +
			"The import then prints the plan per control and replaces the links of each control whose links " +
			"differ from the file, with one call per control: a control gets exactly the links of its rows in the " +
			"framework, so a link the file lacks is removed. The file is the complete mapping of the framework: a " +
			"control it does not name loses its links in the framework, and the plan shows it. Links to other " +
			"frameworks are never touched, and a second run of the same file changes nothing. --dry-run prints " +
			"the plan and changes nothing. On a " +
			"terminal it asks first, unless --yes is given; without a terminal, or with --json, it writes only with " +
			"--yes. With --json it prints the counts and the plan.\n\n" +
			"  oba kazan compliance mapping import ISO27001_MAPPING.csv --dry-run\n" +
			"  oba kazan compliance mapping import ISO27001_MAPPING.csv --yes",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runMappingImport(cmd, args[0], framework, dryRun, yes)
		},
	}
	cmd.Flags().StringVar(&framework, "framework", compliance.DefaultFrameworkKey, "key of the framework the ids belong to")
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}

func runMappingImport(cmd *cobra.Command, path, framework string, dryRun, yes bool) error {
	rows, err := openImport(path, "mapping", func(f *os.File) ([]compliance.MappingRow, error) {
		return compliance.ParseMapping(f)
	})
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	plan, err := compliance.LoadMapping(c, rows, framework)
	if err != nil {
		return err
	}
	return runImport(cmd, importRun{
		what:   "control",
		writes: plan.Counts().ChangedControls,
		print:  func() { compliance.PrintMappingPlan(cmd.OutOrStdout(), cmd.ErrOrStderr(), plan) },
		report: func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
		apply:  func() (int, error) { return compliance.ApplyMapping(c, plan) },
	}, dryRun, yes)
}
