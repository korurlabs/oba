package compliance

import (
	"bytes"
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

func approveRoute(id string) string {
	return "POST " + risksURL + "/" + id + "/approval"
}

// krsk07Approved is KRSK-07 as the approval answers it: approved today by its owner, with the next
// review the owner planned and the next version.
func krsk07Approved() string {
	approved := strings.Replace(krsk07JSON, `"approvedOn":"2026-11-18"`, `"approvedOn":"2026-12-17"`, 1)
	approved = strings.Replace(approved, `"version":4`, `"version":5`, 1)
	return strings.TrimSuffix(approved, "}") + `,"lastReviewedOn":"2026-12-17","nextReviewOn":"2027-12-17"}`
}

// The command reads the risk for its version, sends the next review and the note with it, and
// names the approval it got.
func TestRiskApproveSendsTheVersionOfTheRead(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(approveRoute(idKRSK07), http.StatusCreated, one(krsk07Approved()))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "approve", "krsk-07", "--next-review", "2027-12-17",
		"--note", "  Residual MEDIUM accepted.  ")
	want := `Approved risk KRSK-07 "Single source" (` + idKRSK07 + `): APPROVED on 2026-12-17 by Merthan Tukus, ` +
		"next review 2027-12-17\n"
	if err != nil || out != want {
		t.Fatalf("out %q err %v", out, err)
	}
	body := `{"nextReviewOn":"2027-12-17","note":"Residual MEDIUM accepted.","version":4}`
	if got := api.Request(approveRoute(idKRSK07)).Body; got != body {
		t.Errorf("body = %s", got)
	}
	wantCalls := []string{"GET " + risksURL, "GET " + risksURL + "/" + idKRSK07, approveRoute(idKRSK07)}
	if calls := api.Calls(); !reflect.DeepEqual(calls, wantCalls) {
		t.Errorf("calls = %v", calls)
	}
}

// Without --note no note is sent, so the API records its default note.
func TestRiskApproveWithoutNoteSendsNone(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(approveRoute(idKRSK07), http.StatusCreated, one(krsk07Approved()))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "approve", "KRSK-07", "--next-review", "2027-12-17"); err != nil {
		t.Fatal(err)
	}
	if got := api.Request(approveRoute(idKRSK07)).Body; got != `{"nextReviewOn":"2027-12-17","version":4}` {
		t.Errorf("body = %s", got)
	}
}

// With --json the result is the approved risk, not the read before it.
func TestRiskApproveJSONIsThePost(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(approveRoute(idKRSK07), http.StatusCreated, one(krsk07Approved()))
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "approve", "KRSK-07", "--next-review", "2027-12-17"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	if out := buf.String(); !strings.Contains(out, `"version": 5`) || !strings.Contains(out, `"approvedOn": "2026-12-17"`) {
		t.Errorf("out %s", out)
	}
}

// Anyone but the owner is refused by the API; the message says so and names the owner, and the
// exit status stays the one of a refused call.
func TestRiskApproveByAnotherMemberSaysOnlyTheOwnerCan(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(approveRoute(idKRSK07), http.StatusForbidden,
		`{"success":false,"error":{"code":"KAZ_SEC_015","message":"Only the owner of this risk can approve it.",`+
			`"errorValues":{"riskId":"`+idKRSK07+`"}}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "approve", "KRSK-07", "--next-review", "2027-12-17")
	if err == nil || client.ExitCode(err) != 3 ||
		!strings.Contains(err.Error(), "only the risk owner can approve risk KRSK-07, and that is Merthan Tukus") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}

// A risk changed between the read and the approval is not approved; the message says how to go on.
func TestRiskApproveStaleVersionSaysTheRiskChanged(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(approveRoute(idKRSK07), http.StatusConflict,
		`{"success":false,"error":{"code":"KAZ_STA_033","message":"changed","errorValues":{"riskId":"`+idKRSK07+`","version":"6"}}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "approve", "KRSK-07", "--next-review", "2027-12-17")
	want := "risk KRSK-07 changed since you read it (now version 6), run get again, check what changed and approve again"
	if err == nil || err.Error() != want {
		t.Errorf("err = %v", err)
	}
}

// The next review day is required and must be a calendar day; both are refused before any call.
func TestRiskApproveRefusals(t *testing.T) {
	for _, tc := range []struct {
		args []string
		want string
	}{
		{[]string{"KRSK-07"}, "--next-review is required"},
		{[]string{"KRSK-07", "--next-review", "17.12.2027"}, "--next-review:"},
		{[]string{}, "accepts 1 arg(s)"},
	} {
		api := newAPI(t)
		_, _, err := runCLI(t, "", append([]string{"kazan", "compliance", "risk", "approve"}, tc.args...)...)
		if err == nil || !strings.Contains(err.Error(), tc.want) {
			t.Errorf("%v: err = %v, want %q", tc.args, err, tc.want)
		}
		if calls := api.Calls(); len(calls) != 0 {
			t.Errorf("%v: calls = %v", tc.args, calls)
		}
	}
}

// risk get names the approver and the approval day; once the approver's user is gone, the id
// stands in for the name.
func TestRiskGetPrintsTheApprover(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-07")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Approval:        APPROVED\n", "Approved on:     2026-11-18\n", "Approved by:     Merthan Tukus\n"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}

	gone := strings.Replace(krsk07JSON, `"approvedBy":{"id":"`+idOwner+`","firstName":"Merthan","lastName":"Tukus"}`,
		`"approvedBy":{"id":"`+idOwner+`","firstName":null,"lastName":null}`, 1)
	api = newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, gone)
	out, _, err = runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-07")
	if err != nil {
		t.Fatal(err)
	}
	if want := "Approved by:     " + idOwner + "\n"; !strings.Contains(out, want) {
		t.Errorf("out lacks %q:\n%s", want, out)
	}
}
