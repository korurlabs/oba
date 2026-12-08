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
	kpol07Row   = `{"id":"` + idKPOL07 + `","key":"KPOL-07","number":7,"title":"Access control policy","ownerRole":"CISO",` +
		`"reviewIntervalMonths":12,"lastReviewedOn":"2026-12-08","nextReviewOn":"2027-12-08","updatedById":null,` +
		`"updatedByFirstName":null,"updatedByLastName":null,"createdAt":"2026-12-08T08:00:00Z","updatedAt":"2026-12-08T08:00:00Z"}`
	kpol07JSON = `{"id":"` + idKPOL07 + `","key":"KPOL-07","number":7,"title":"Access control policy","ownerRole":"CISO",` +
		`"body":"## Purpose\n\nOnly who needs it gets in.","reviewIntervalMonths":12,"lastReviewedOn":"2026-12-08",` +
		`"nextReviewOn":"2027-12-08","controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}],` +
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
	api.Handle("GET "+policiesURL, func(w http.ResponseWriter, r *http.Request) {
		q := r.URL.Query()
		if q.Get("controlId") != idMFA || q.Get("ownerRole") != "CISO" || q.Get("reviewDue") != "true" ||
			q.Get("search") != "access" || q.Get("sortBy") != "nextReviewOn" || q.Get("sortDirection") != "ASC" || q.Has("status") {
			t.Errorf("query = %s", r.URL.RawQuery)
		}
		_, _ = w.Write([]byte(data(kpol07Row)))
	})
	out, _, err := runCLI(t, "", "kazan", "compliance", "policy", "list", "--search", "access", "--owner", "CISO",
		"--control", "KCTL-01", "--review-due", "--sort-by", "nextReviewOn", "--sort-dir", "asc")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY      NEXT REVIEW  LAST REVIEW  INTERVAL   OWNER  TITLE\n" +
		"KPOL-07  2027-12-08   2026-12-08   12 months  CISO   Access control policy\n"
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
	for _, s := range []string{"Key:          KPOL-07\n", "Review:       every 12 months\n", "Next review:  2027-12-08\n",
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
	in := `{"title":"Access control policy","ownerRole":"CISO","reviewIntervalMonths":12,"body":"Text","controlIds":[]}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "policy", "create")
	if err != nil || out != `Created policy KPOL-07 "Access control policy" (`+idKPOL07+"), next review 2027-12-08\n" {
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
	in := `{"title": "Access control policy", "ownerRole": "CISO", "reviewIntervalMonths": 12, "body": "old", "controlIds": []}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "policy", "create", "--body-file", path,
		"--control", "KCTL-01,kctl-01,Backups tested"); err != nil {
		t.Fatal(err)
	}
	want := `{"body":"## Purpose\n\n\"Quoted\" text.\n","controlIds":["` + idMFA + `","` + idBackup + `"],` +
		`"ownerRole":"CISO","reviewIntervalMonths":12,"title":"Access control policy"}`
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
	out, _, err := runCLI(t, `{"version": 3, "reviewIntervalMonths": 6}`, "kazan", "compliance", "policy", "update", "KPOL-07")
	if err != nil || out != `Updated policy KPOL-07 "Access control policy" (`+idKPOL07+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"body":"## Purpose\n\nOnly who needs it gets in.","controlIds":["` + idMFA + `"],"ownerRole":"CISO",` +
		`"reviewIntervalMonths":6,"title":"Access control policy","version":3}`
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
	out, _, err := runCLI(t, `{"version": 3, "ownerRole": "CISO", "controlIds": ["`+idMFA+`"]}`, "kazan", "compliance",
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

func TestPolicyReviewSendsTheVersionRead(t *testing.T) {
	api := newAPI(t)
	servePolicy(api)
	api.Respond("POST "+kpol07Route+"/review", http.StatusOK, one(kpol07JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "policy", "review", "KPOL-07")
	if err != nil || out != `Reviewed policy KPOL-07 "Access control policy" (`+idKPOL07+"), next review 2027-12-08\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request("POST " + kpol07Route + "/review").Body; body != `{"version":3}` {
		t.Errorf("body = %s", body)
	}
}

func TestPolicyReviewOfAnOlderVersionSaysThePolicyChanged(t *testing.T) {
	api := newAPI(t)
	servePolicy(api)
	api.Respond("POST "+kpol07Route+"/review", http.StatusConflict, `{"success":false,"error":{"code":"KAZ_STA_035",`+
		`"message":"changed","errorValues":{"version":"3"}}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "policy", "review", "KPOL-07", "--version", "2")
	if err == nil || err.Error() != "policy KPOL-07 changed since you read it (now version 3), run get again" {
		t.Errorf("err = %v", err)
	}
	if body := api.Request("POST " + kpol07Route + "/review").Body; body != `{"version":2}` {
		t.Errorf("body = %s", body)
	}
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
