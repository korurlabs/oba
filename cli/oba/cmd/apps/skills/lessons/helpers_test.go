package lessons

import (
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
)

// run runs oba skills lessons.
func run(t *testing.T, stdin string, args ...string) (string, error) {
	t.Helper()
	return skillstest.Run(t, []*cobra.Command{NewCmd()}, stdin, args...)
}
