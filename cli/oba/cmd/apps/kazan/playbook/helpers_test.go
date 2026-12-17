package playbook

import (
	"bytes"
	"net/http"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idKPBK1     = "e0000000-0000-4000-8000-000000000001"
	idKRBK1     = "f0000000-0000-4000-8000-000000000001"
	idKRBK4     = "f0000000-0000-4000-8000-000000000004"
	idKCTL7     = "c0000000-0000-4000-8000-000000000007"
	idKCTL12    = "c0000000-0000-4000-8000-000000000012"
	idKAST3     = "a0000000-0000-4000-8000-000000000003"
	listURL     = "/kazan/playbooks"
	itemURL     = "/kazan/playbooks/" + idKPBK1
	runbooksURL = "/kazan/runbooks"
	kpbk1Row    = `{"id":"` + idKPBK1 + `","key":"KPBK-01","number":1,"title":"Ransomware","runbookCount":2,"updatedAt":"2026-12-08T09:02:00Z"}`
	kpbk1List   = `{"data":[` + kpbk1Row + `]}`
	noneList    = `{"data":[]}`
	kpbk1JSON   = `{"id":"` + idKPBK1 + `","key":"KPBK-01","number":1,"title":"Ransomware",` +
		`"description":"Files are encrypted.\nA ransom note appears.",` +
		`"runbooks":[{"runbookId":"` + idKRBK1 + `","runbookKey":"KRBK-01","runbookTitle":"Restore database"},` +
		`{"runbookId":"` + idKRBK4 + `","runbookKey":"KRBK-04","runbookTitle":"Isolate hosts"}],` +
		`"controls":[{"id":"` + idKCTL7 + `","key":"KCTL-07","name":"Backups","outcome":"EFFECTIVE"}],` +
		`"assets":[{"id":"` + idKAST3 + `","key":"KAST-03","name":"Production database","criticality":"HIGH"}],` +
		`"updatedById":"u1","updatedByFirstName":"Ada","updatedByLastName":"Lovelace",` +
		`"createdAt":"2026-12-08T08:15:00Z","updatedAt":"2026-12-08T09:02:00Z","version":3}`
	kpbk1Body = `{"data":` + kpbk1JSON + `}`
)

func newRoot() *cobra.Command {
	return clitest.AppRoot("kazan", NewCmd())
}

func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// newPlaybookAPI starts a mock API signed in to OrgIDAcme with no terminal on stdin. SetupHome
// clears OBA_TOKEN and the API URL variables, so no call leaves the test.
func newPlaybookAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

// respondByKey answers the list read of path with body, and fails the test unless the read asks
// for exactly the key filter with key, never a search.
func respondByKey(t *testing.T, api *clitest.MockAPI, path, key, body string) {
	t.Helper()
	api.Handle("GET "+path, func(w http.ResponseWriter, r *http.Request) {
		if got := r.URL.RawQuery; got != "key="+key {
			t.Errorf("%s query = %q, want key=%s", path, got, key)
		}
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(body))
	})
}

// runbookKRBK1 answers the key lookup of KRBK-01.
func runbookKRBK1(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	respondByKey(t, api, runbooksURL, "KRBK-01",
		`{"data":[{"id":"`+idKRBK1+`","key":"KRBK-01","number":1,"title":"Restore database","stepCount":2}]}`)
}

// withJSON turns --json on for the test and returns the buffer the result is flushed to.
func withJSON(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return &buf
}
