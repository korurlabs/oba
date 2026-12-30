package guardrail

import (
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
)

// run runs oba skills guardrail.
func run(t *testing.T, args ...string) (string, error) {
	t.Helper()
	return skillstest.Run(t, []*cobra.Command{NewCmd()}, "", args...)
}
