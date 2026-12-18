package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// A policy as the list sends it (no text, no controls, no version) and as its detail and every
// write answer it, covering KCTL-01.
const (
	policiesURL = "/kazan/compliance/policies"
	idKPOL07    = "p0000000-0000-4000-8000-000000000107"
	kpol07Row   = `{"id":"` + idKPOL07 + `","key":"KPOL-07","number":7,"title":"Access control policy",` + ownerJSON +
		`"updatedById":null,"updatedByFirstName":null,"updatedByLastName":null,"createdAt":"2026-12-08T08:00:00Z","updatedAt":"2026-12-08T08:00:00Z"}`
	kpol07JSON = `{"id":"` + idKPOL07 + `","key":"KPOL-07","number":7,"title":"Access control policy",` + ownerJSON +
		`"body":"## Purpose\n\nOnly who needs it gets in.","controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}],` +
		`"controlIds":["` + idMFA + `"],"createdById":null,"createdByFirstName":null,"createdByLastName":null,` +
		`"updatedById":null,"updatedByFirstName":null,"updatedByLastName":null,"createdAt":"2026-12-08T08:00:00Z",` +
		`"updatedAt":"2026-12-08T08:00:00Z","version":3}`
	kpol07Route = policiesURL + "/" + idKPOL07
)

func servePolicy(api interface {
	Respond(route string, status int, body string)
}) {
	api.Respond("GET "+policiesURL+"?key=KPOL-07", http.StatusOK, data(kpol07Row))
	api.Respond("GET "+kpol07Route, http.StatusOK, one(kpol07JSON))
}

func TestPolicyListSendsFiltersAndPrintsTheRegister(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Handle("GET "+policiesURL, func(w http.ResponseWriter, r *http.Request) {
		q := r.URL.Query()
		if q.Get("controlId") != idMFA || q.Get("ownerId") != idOwner ||
			q.Get("search") != "access" || q.Get("sortBy") != "title" || q.Get("sortDirection") != "ASC" || q.Has("status") {
			t.Errorf("query = %s", r.URL.RawQuery)
		}
		_, _ = w.Write([]byte(data(kpol07Row)))
	})
	out, _, err := runCLI(t, "", "kazan", "compliance", "policy", "list", "--search", "access", "--owner", "CISO@example.com",
		"--control", "KCTL-01", "--sort-by", "title", "--sort-dir", "asc")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY      OWNER          TITLE\n" +
		"KPOL-07  Merthan Tukus  Access control policy\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

func TestPolicyListEmptyAndBadSort(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+policiesURL, http.StatusOK, `{"data":[]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "policy", "list")
	if err != nil || out != "No policies found.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if _, _, err := runCLI(t, "", "kazan", "compliance", "policy", "list", "--sort-by", "status"); err == nil ||
		!strings.Contains(err.Error(), `invalid --sort-by "status"`) {
		t.Errorf("err = %v", err)
	}
	if _, _, err := runCLI(t, "", "kazan", "compliance", "policy", "list", "--status", "ACTIVE"); err == nil ||
		!strings.Contains(err.Error(), "unknown flag: --status") {
		t.Errorf("err = %v", err)
	}
}

func TestPolicyGetResolvesTheExactKeyAndPrintsTheText(t *testing.T) {
	api := newAPI(t)
	servePolicy(api)
	out, _, err := runCLI(t, "", "kazan", "compliance", "policy", "get", "kpol-07")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Key:          KPOL-07\n", "Owner:        Merthan Tukus\n", "Position:     CISO\n",
		"  KCTL-01  PASS  MFA enforced\n", "## Purpose\n\nOnly who needs it gets in.\n"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET "+policiesURL || calls[1] != "GET "+kpol07Route {
		t.Errorf("calls = %v", calls)
	}
}

func TestPolicyGetJSONIsTheDetail(t *testing.T) {
	api := newAPI(t)
	servePolicy(api)
	out, err := runJSON(t, "kazan", "compliance", "policy", "get", "KPOL-07")
	if err != nil || !strings.HasPrefix(strings.TrimSpace(out), "{") || !strings.Contains(out, `"version": 3`) {
		t.Errorf("out %s err %v", out, err)
	}
}

func TestPolicyGetMissingKeyExits2AndPicksNoNeighbour(t *testing.T) {
	api := newAPI(t)
	api.Handle("GET "+policiesURL, func(w http.ResponseWriter, r *http.Request) {
		if q := r.URL.Query(); q.Get("key") != "KPOL-7" || q.Has("search") {
			t.Errorf("query = %s, want key=KPOL-7 and no search", r.URL.RawQuery)
		}
		_, _ = w.Write([]byte(`{"data":[]}`))
	})
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "get", "KPOL-7")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "policy KPOL-7 not found in this organization") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestPolicyGetRefusesABareNumberAndAmbiguousKeys(t *testing.T) {
	api := newAPI(t)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "policy", "get", "7"); err == nil ||
		!strings.Contains(err.Error(), "KPOL-07") {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
	api.Respond("GET "+policiesURL+"?key=KPOL-07", http.StatusOK, data(kpol07Row, kpol07Row))
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "get", "KPOL-07")
	if err == nil || !strings.HasPrefix(err.Error(), "2 policies have key KPOL-07") || !strings.Contains(err.Error(), idKPOL07) {
		t.Errorf("err = %v", err)
	}
}

func TestPolicyCreateSendsStdinUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+policiesURL, http.StatusCreated, one(kpol07JSON))
	in := `{"title":"Access control policy","ownerId":"` + idOwner + `","body":"Text","controlIds":[]}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "policy", "create")
	if err != nil || out != `Created policy KPOL-07 "Access control policy" (`+idKPOL07+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request("POST " + policiesURL).Body; body != in {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestPolicyCreateTakesTheBodyFileAndControlFlags(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+policiesURL, http.StatusCreated, one(kpol07JSON))
	path := writeFile(t, "policy.md", "## Purpose\n\n\"Quoted\" text.\n")
	in := `{"title": "Access control policy", "ownerId": "` + idOwner + `", "body": "old", "controlIds": []}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "policy", "create", "--body-file", path,
		"--control", "KCTL-01,kctl-01,Backups tested"); err != nil {
		t.Fatal(err)
	}
	want := `{"body":"## Purpose\n\n\"Quoted\" text.\n","controlIds":["` + idMFA + `","` + idBackup + `"],` +
		`"ownerId":"` + idOwner + `","title":"Access control policy"}`
	if body := api.Request("POST " + policiesURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestPolicyCreateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "policy", "create"}
	assertWriteRefused(t, `{"title": "Access", "status": "ACTIVE"}`, `unknown field "status"`, args...)
	assertWriteRefused(t, `"Access"`, "stdin must hold one JSON object, not a string", args...)
	assertWriteRefused(t, `{}`, "failed to read the policy text", append(args, "--body-file", "/no/such/file.md")...)
}

func TestPolicyUpdatePartialKeepsTheTextAndControls(t *testing.T) {
	api := newWriteAPI(t)
	servePolicy(api)
	api.Respond("PUT "+kpol07Route, http.StatusOK, one(kpol07JSON))
	out, _, err := runCLI(t, `{"version": 3, "title": "Access policy"}`, "kazan", "compliance", "policy", "update", "KPOL-07")
	if err != nil || out != `Updated policy KPOL-07 "Access control policy" (`+idKPOL07+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"body":"## Purpose\n\nOnly who needs it gets in.","controlIds":["` + idMFA + `"],"ownerId":"` + idOwner + `",` +
		`"title":"Access policy","version":3}`
	if body := api.Request("PUT " + kpol07Route).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestPolicyUpdateBodyFileAndControlWithOnlyTheVersion(t *testing.T) {
	api := newWriteAPI(t)
	servePolicy(api)
	api.Respond("PUT "+kpol07Route, http.StatusOK, one(kpol07JSON))
	path := writeFile(t, "policy.md", "New text")
	if _, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "policy", "update", "KPOL-07",
		"--body-file", path, "--control", "KCTL-02"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + kpol07Route).Body
	if !strings.Contains(body, `"body":"New text"`) || !strings.Contains(body, `"controlIds":["`+idBackup+`"]`) {
		t.Errorf("body = %s", body)
	}
}

func TestPolicyUpdateEqualValuesSendsNoPut(t *testing.T) {
	api := newWriteAPI(t)
	servePolicy(api)
	out, _, err := runCLI(t, `{"version": 3, "ownerId": "`+idOwner+`", "controlIds": ["`+idMFA+`"]}`, "kazan", "compliance",
		"policy", "update", "KPOL-07")
	if err != nil || out != `Nothing to update: policy KPOL-07 "Access control policy" (`+idKPOL07+") already has these values.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestPolicyUpdateOnAStaleVersionSaysThePolicyChanged(t *testing.T) {
	api := newWriteAPI(t)
	servePolicy(api)
	api.Respond("PUT "+kpol07Route, http.StatusConflict, `{"success":false,"error":{"code":"KAZ_STA_035",`+
		`"message":"changed","errorValues":{"policyId":"`+idKPOL07+`","version":"4"}}}`)
	_, _, err := runCLI(t, `{"version": 3, "title": "New"}`, "kazan", "compliance", "policy", "update", "KPOL-07")
	if err == nil || err.Error() != "policy KPOL-07 changed since you read it (now version 4), run get again" {
		t.Errorf("err = %v", err)
	}
}

func TestPolicyUpdateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "policy", "update", "KPOL-07"}
	assertWriteRefused(t, `{}`, terminal.ErrNothingToUpdate.Error(), args...)
	assertWriteRefused(t, `{"title": "New"}`, `"version" is required`, args...)
	assertWriteRefused(t, `{"version": 3, "status": "RETIRED"}`, `unknown field "status"`, args...)
}

func TestPolicyDeleteResolvesExactlyThenDeletes(t *testing.T) {
	api := newAPI(t)
	servePolicy(api)
	api.Respond("DELETE "+kpol07Route, http.StatusOK, `{"success":true}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "policy", "delete", "KPOL-07", "--yes")
	if err != nil || out != `Deleted policy KPOL-07 "Access control policy" (`+idKPOL07+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 3 || calls[2] != "DELETE "+kpol07Route {
		t.Errorf("calls = %v", calls)
	}
}

// The policy pages have no fixed place in Kalkan, so the import refuses to guess one.
func TestPolicyImportWithoutFromIsAUsageError(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "import", "--owner", idOwner, "--dry-run")
	if err == nil || !strings.Contains(err.Error(), `required flag(s) "from" not set`) {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestPolicyImportReadsBelowTheFromPage(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET /kalkan/pages", http.StatusOK, `{"data":[]}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "import", "--from", "/isms/policies/", "--owner", idOwner,
		"--dry-run")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "No Kalkan page at isms/policies") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}

func TestPolicyImportBadFromPathFailsBeforeAnyCall(t *testing.T) {
	api := newAPI(t)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "policy", "import", "--from", "a//b", "--owner", idOwner,
		"--dry-run"); err == nil {
		t.Fatal("no error")
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// Without --owner the import is a usage error and nothing is read: every created policy needs an
// owner, and the import names none on its own.
func TestPolicyImportWithoutOwnerIsAUsageError(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "import", "--from", "isms/policies", "--dry-run")
	if err == nil || !strings.Contains(err.Error(), `required flag(s) "owner" not set`) {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// An owner e-mail no member has stops the import after the member read, before any Kalkan page is
// read or any policy written.
func TestPolicyImportUnknownOwnerReadsNoPage(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "import", "--from", "isms/policies",
		"--owner", "nobody@example.com", "--dry-run")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), `--owner: no member of the organization matches "nobody@example.com"`) {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+membersURL {
		t.Errorf("calls = %v", calls)
	}
}
