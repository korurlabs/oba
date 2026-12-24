package folder

import (
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// documentAPI starts a mock API signed in to Acme.
func documentAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

// runCLI runs "oba <args>" in process on a fresh "oba drive" tree with only this package's
// commands, as the oba root adds them.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, clitest.AppRoot("drive", NewCmd()), stdin, args...)
}
