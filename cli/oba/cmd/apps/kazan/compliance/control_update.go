package compliance

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const controlUpdateHelp = `Changes only the fields whose flags are given and keeps the others, the outcome and the
status included; 'control outcome' and 'control status' change those. --description "" and
--category "" clear them; --name, --expected and --weight cannot be empty.
  oba kazan compliance control update MFA enforced --weight 20
` + controlRefHelp

func newControlUpdateCmd() *cobra.Command {
	var name, expected, description, category string
	var weight, sortOrder int
	cmd := &cobra.Command{
		Use:   "update <control>",
		Short: "Change the given fields of a control",
		Long:  controlUpdateHelp,
		RunE: func(cmd *cobra.Command, args []string) error {
			in := compliance.UpdateInput{
				Name:        changed(cmd, "name", name),
				Expected:    changed(cmd, "expected", expected),
				Weight:      changedInt(cmd, "weight", weight),
				Description: changed(cmd, "description", description),
				SortOrder:   changedInt(cmd, "sort-order", sortOrder),
				Category:    changed(cmd, "category", category),
			}
			if err := in.CheckUpdate(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			updated, err := compliance.UpdateControl(c, controlArg(args), in)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated control %s\n", compliance.Label(updated))
			return nil
		},
	}
	f := cmd.Flags()
	f.StringVar(&name, "name", "", "new name")
	f.StringVar(&expected, "expected", "", "new expected result")
	f.IntVar(&weight, "weight", 0, "new weight, 1 to 100")
	f.StringVar(&description, "description", "", `new description ("" clears it)`)
	f.IntVar(&sortOrder, "sort-order", 0, "new position within its category, 0 to 9999")
	f.StringVar(&category, "category", "", `new category ("" clears it): `+strings.Join(compliance.Categories, ", "))
	return cmd
}
