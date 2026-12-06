package guardrail

import (
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/kayatest"
)

// run runs oba kaya guardrail.
func run(t *testing.T, args ...string) (string, error) {
	t.Helper()
	return kayatest.Run(t, []*cobra.Command{NewCmd()}, "", args...)
}
