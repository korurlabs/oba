package settings

import (
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// newRoot builds a fresh "oba ulak" tree with only this package's commands, as the oba root adds them.
func newRoot() *cobra.Command {
	return clitest.AppRoot("ulak", NewCmd())
}

// runCLI runs "oba <args>" in process on a fresh tree; see clitest.RunCLI.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// newSettingsAPI starts a mock API serving the Kazan settings request schema and /users/me,
// signed in with Acme as the current organization and no terminal on stdin.
func newSettingsAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	api.ServeDocs("testdata/api-docs-vulnerability-settings.json")
	api.Respond("GET /users/me", 200, clitest.UserMeJSON)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}
