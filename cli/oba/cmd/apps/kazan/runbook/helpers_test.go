package runbook

import (
	"bytes"
	"net/http"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idKRBK1   = "f0000000-0000-4000-8000-000000000001"
	idStep1   = "f1000000-0000-4000-8000-000000000001"
	idStep2   = "f1000000-0000-4000-8000-000000000002"
	idKCTL7   = "c0000000-0000-4000-8000-000000000007"
	idKCTL12  = "c0000000-0000-4000-8000-000000000012"
	idKAST3   = "a0000000-0000-4000-8000-000000000003"
	listURL   = "/kazan/runbooks"
	itemURL   = "/kazan/runbooks/" + idKRBK1
	krbk1Row  = `{"id":"` + idKRBK1 + `","key":"KRBK-01","number":1,"title":"Restore database","stepCount":2,"updatedAt":"2026-12-08T09:02:00Z"}`
	krbk1List = `{"data":[` + krbk1Row + `]}`
	noneList  = `{"data":[]}`
	krbk1JSON = `{"id":"` + idKRBK1 + `","key":"KRBK-01","number":1,"title":"Restore database",` +
		`"description":"Proves the restore.\nWithin the RTO.",` +
		`"steps":[{"id":"` + idStep1 + `","title":"Find the restore point","instructions":"Read the earliest\nand latest restore time.",` +
		`"command":"az postgres flexible-server show --name production-db","expectedOutcome":"Both times are printed."},` +
		`{"id":"` + idStep2 + `","title":"Check the data","instructions":"Count the rows of the orders table.","command":null,` +
		`"expectedOutcome":"The count matches production."}],` +
		`"controls":[{"id":"` + idKCTL7 + `","key":"KCTL-07","name":"Backups","outcome":"EFFECTIVE"}],` +
		`"assets":[{"id":"` + idKAST3 + `","key":"KAST-03","name":"Production database","criticality":"HIGH"}],` +
		`"updatedById":"u1","updatedByFirstName":"Ada","updatedByLastName":"Lovelace",` +
		`"createdAt":"2026-12-08T08:15:00Z","updatedAt":"2026-12-08T09:02:00Z","version":3}`
	krbk1Body = `{"data":` + krbk1JSON + `}`
)

func newRoot() *cobra.Command {
	return clitest.AppRoot("kazan", NewCmd())
}

func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// newRunbookAPI starts a mock API serving the runbook request schemas, signed in to OrgIDAcme
// with no terminal on stdin. SetupHome clears OBA_TOKEN and the API URL variables, so no call
// leaves the test.
func newRunbookAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	api.ServeDocs("testdata/api-docs-runbook.json")
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

// respondByKey answers the list read of a key lookup with body, and fails the test unless the
// read asks for exactly the key filter with key, never a search.
func respondByKey(t *testing.T, api *clitest.MockAPI, key, body string) {
	t.Helper()
	api.Handle("GET "+listURL, func(w http.ResponseWriter, r *http.Request) {
		if got := r.URL.RawQuery; got != "key="+key {
			t.Errorf("query = %q, want key=%s", got, key)
		}
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(body))
	})
}

// withJSON turns --json on for the test and returns the buffer the result is flushed to.
func withJSON(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return &buf
}
