package delivery

import (
	"testing"

	"github.com/korurlabs/oba-cli/cmd/apps/skills/hook"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
)

// run runs oba skills with the delivery commands and the hooks, which read what they deliver.
func run(t *testing.T, stdin string, args ...string) (string, error) {
	t.Helper()
	return skillstest.Run(t, append(NewCmds(), hook.NewCmd()), stdin, args...)
}
