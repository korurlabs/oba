package propose

import (
	"testing"

	deliverycmd "github.com/korurlabs/oba-cli/cmd/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/hook"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
)

// run runs oba skills with propose, the delivery commands that prepare the checkout it proposes
// from, and the hooks whose guard it relies on.
func run(t *testing.T, stdin string, args ...string) (string, error) {
	t.Helper()
	return skillstest.Run(t, append(deliverycmd.NewCmds(), hook.NewCmd(), NewCmd()), stdin, args...)
}
