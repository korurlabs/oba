package compliance

import (
	"bytes"
	"net/http"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/kazan/boardflag"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idMFA       = "c0000000-0000-4000-8000-000000000001"
	idBackup    = "c0000000-0000-4000-8000-000000000002"
	controlsURL = "/kazan/compliance/controls"
	// mfaRowJSON and backupRowJSON are the controls as the control list sends them: no version and no
	// requirement ids.
	mfaRowJSON = `{"id":"` + idMFA + `","key":"KCTL-01","number":1,"name":"MFA enforced","description":"Why","expected":"Every account signs in with MFA",` +
		`"weight":10,"category":"IDENTITY","outcome":"PASS","status":"DONE","updatedAt":"2026-11-25T10:00:00Z"}`
	backupRowJSON = `{"id":"` + idBackup + `","key":"KCTL-02","number":2,"name":"Backups tested","description":null,"expected":"A restore ran this quarter",` +
		`"weight":5,"category":null,"outcome":"TODO","status":"NOT_STARTED","updatedAt":"2026-11-25T10:00:00Z"}`
	controlsJSON = `{"data":[` + mfaRowJSON + `,` + backupRowJSON + `]}`
	// mfaJSON and backupJSON are the details of the same controls, as their read and every write answer
	// them: KCTL-01 serves the NIS2 requirement, KCTL-02 serves A.8.13, and neither protects an asset.
	mfaJSON = `{"id":"` + idMFA + `","key":"KCTL-01","number":1,"name":"MFA enforced","description":"Why","expected":"Every account signs in with MFA",` +
		`"weight":10,"category":"IDENTITY","outcome":"PASS","status":"DONE","requirementIds":["` + idNIS2 + `"],"assetIds":[],"version":3,` +
		`"updatedAt":"2026-11-25T10:00:00Z"}`
	backupJSON = `{"id":"` + idBackup + `","key":"KCTL-02","number":2,"name":"Backups tested","description":null,"expected":"A restore ran this quarter",` +
		`"weight":5,"category":null,"outcome":"TODO","status":"NOT_STARTED","requirementIds":["` + idA813 + `"],"assetIds":[],"version":7,` +
		`"updatedAt":"2026-11-25T10:00:00Z"}`
)

// newRoot builds oba kazan with the persistent --board flag the real group has, so that a test
// proves the compliance commands never need it.
func newRoot() *cobra.Command {
	root := clitest.AppRoot("kazan", NewCmd())
	group, _, _ := root.Find([]string{"kazan"})
	boardflag.Add(group)
	return root
}

func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// runJSON runs the command with --json output and returns what it would print.
func runJSON(t *testing.T, args ...string) (string, error) {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, "", args...); err != nil {
		return "", err
	}
	if err := jsonout.Flush(); err != nil {
		return "", err
	}
	return buf.String(), nil
}

// newAPI starts a mock API serving the two controls, as list rows and as details, signed in to Acme with no default board, and
// with stdin not a terminal.
func newAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	api.Respond("GET "+controlsURL, http.StatusOK, controlsJSON)
	api.Respond(controlRoute("GET", idMFA, ""), http.StatusOK, `{"data":`+mfaJSON+`}`)
	api.Respond(controlRoute("GET", idBackup, ""), http.StatusOK, `{"data":`+backupJSON+`}`)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

func controlRoute(method, id, suffix string) string {
	return method + " " + controlsURL + "/" + id + suffix
}

// The frameworks and requirements the framework, requirement and mapping tests serve.
const (
	frameworksURL   = "/kazan/compliance/frameworks"
	requirementsURL = "/kazan/compliance/requirements"
	isoQuery        = "?frameworkKey=ISO27001%3A2022"
	idA516          = "b0000000-0000-4000-8000-000000000516"
	idA813          = "b0000000-0000-4000-8000-000000000813"
	idA8130         = "b0000000-0000-4000-8000-000000008130"
	frameworksJSON  = `{"data":[{"id":"f1","key":"ISO27001:2022","name":"ISO/IEC 27001","version":"2022","publisher":"ISO/IEC",` +
		`"description":null,"readiness":{"requirementCount":93,"applicableCount":90,"notApplicableCount":3,"implementedCount":40,` +
		`"partiallyImplementedCount":10,"notImplementedCount":40,"readinessPercentage":50}}]}`
	a516JSON = `{"id":"` + idA516 + `","key":"ISO27001:2022/A.5.16","frameworkKey":"ISO27001:2022","code":"A.5.16",` +
		`"title":"Identity management","theme":"ORGANIZATIONAL","applicable":true,"justification":null,"status":"NOT_IMPLEMENTED","controls":[]}`
	a813JSON = `{"id":"` + idA813 + `","key":"ISO27001:2022/A.8.13","frameworkKey":"ISO27001:2022","code":"A.8.13",` +
		`"title":"Information backup","description":"Keep restorable copies.","guidance":"Run a restore drill each quarter.",` +
		`"theme":"TECHNOLOGICAL","applicable":true,"justification":null,"status":"PARTIALLY_IMPLEMENTED",` +
		`"controls":[{"id":"` + idBackup + `","key":"KCTL-02","name":"Backups tested","outcome":"TODO"}]}`
	a8130JSON = `{"id":"` + idA8130 + `","key":"ISO27001:2022/A.8.130","frameworkKey":"ISO27001:2022","code":"A.8.130",` +
		`"title":"Not a real one","theme":"TECHNOLOGICAL","applicable":false,"justification":"No","status":"NOT_APPLICABLE","controls":[]}`
	requirementsJSON = `{"data":[` + a516JSON + `,` + a813JSON + `,` + a8130JSON + `]}`

	// idNIS2 is a requirement of a second framework linked to KCTL-01, which an ISO mapping import and
	// a control field edit must send back unchanged.
	idNIS2   = "b0000000-0000-4000-8000-00000000a212"
	nis2JSON = `{"id":"` + idNIS2 + `","key":"NIS2/21.2.j","frameworkKey":"NIS2","code":"21.2.j",` +
		`"title":"Multi-factor authentication","theme":null,"applicable":true,"justification":null,"status":"IMPLEMENTED",` +
		`"controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}]}`
	// allRequirementsJSON is the unfiltered requirement list: the ISO rows, then the NIS2 one.
	allRequirementsJSON = `{"data":[` + a516JSON + `,` + a813JSON + `,` + a8130JSON + `,` + nis2JSON + `]}`
)
