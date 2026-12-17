package compliance

import (
	"bytes"
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idReviewer = "u0000000-0000-4000-8000-000000000001"
	// krsk07ReviewsJSON is the history of KRSK-07 after two reviews, newest first as the API orders it.
	krsk07ReviewsJSON = `"lastReviewedOn":"2026-12-09","nextReviewOn":"2027-06-09","reviews":[` +
		`{"id":"r2","reviewedOn":"2026-12-09","outcome":"RESIDUAL_ACCEPTED","note":"Residual MEDIUM accepted by the CISO ` +
		`in the weekly ISMS meeting after the restore drill","nextReviewOn":"2027-06-09",` +
		`"reviewers":[{"id":"` + idReviewer + `","firstName":"Merthan","lastName":"Tukus"},` +
		`{"id":"u2","firstName":"Berkhan","lastName":"Tukus"}],"createdById":"` + idReviewer + `","createdAt":"2026-12-09T10:00:00Z"},` +
		`{"id":"r1","reviewedOn":"2026-06-01","outcome":"NO_CHANGE","note":"Nothing changed","nextReviewOn":"2026-12-01",` +
		`"reviewers":[],"createdById":"` + idReviewer + `","createdAt":"2026-06-01T10:00:00Z"}]`
)

// krsk07Reviewed is KRSK-07 as the review answers it: approved by the review, with its history
// and the next version.
func krsk07Reviewed() string {
	reviewed := strings.Replace(krsk07JSON, `"version":4`, `"version":5`, 1)
	return strings.TrimSuffix(reviewed, "}") + "," + krsk07ReviewsJSON + "}"
}

func reviewRoute(id string) string {
	return "POST " + risksURL + "/" + id + "/reviews"
}

// Without a version the command reads the risk and sends the version of that read with the keys
// of stdin, then names the risk, its approval and its next review.
func TestRiskReviewAddFillsTheVersionFromTheRead(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(reviewRoute(idKRSK07), http.StatusCreated, one(krsk07Reviewed()))
	in := `{"reviewedOn": "2026-12-09", "outcome": "NO_CHANGE", "note": "Reassessed", "nextReviewOn": "2027-06-09",
	  "reviewerIds": ["` + idReviewer + `"]}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "risk", "review", "add", "krsk-07")
	if err != nil || out != `Reviewed risk KRSK-07 "Single source" (`+idKRSK07+"): approval APPROVED, next review 2027-06-09\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"nextReviewOn":"2027-06-09","note":"Reassessed","outcome":"NO_CHANGE","reviewedOn":"2026-12-09",` +
		`"reviewerIds":["` + idReviewer + `"],"version":4}`
	if body := api.Request(reviewRoute(idKRSK07)).Body; body != want {
		t.Errorf("body = %s", body)
	}
	wantCalls := []string{"GET " + risksURL, "GET " + risksURL + "/" + idKRSK07, reviewRoute(idKRSK07)}
	if calls := api.Calls(); !reflect.DeepEqual(calls, wantCalls) {
		t.Errorf("calls = %v", calls)
	}
}

// A version given on stdin is the one the review is based on: the object goes as it is, keys in
// their order.
func TestRiskReviewAddWithVersionSendsStdinUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(reviewRoute(idKRSK07), http.StatusCreated, one(krsk07Reviewed()))
	in := `{"version": 3, "reviewedOn": "2026-12-09", "outcome": "NO_CHANGE", "note": "Same", "nextReviewOn": "2027-06-09"}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "risk", "review", "add", "KRSK-07"); err != nil {
		t.Fatal(err)
	}
	want := `{"version":3,"reviewedOn":"2026-12-09","outcome":"NO_CHANGE","note":"Same","nextReviewOn":"2027-06-09"}`
	if body := api.Request(reviewRoute(idKRSK07)).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestRiskReviewAddStaleVersionSaysTheRiskChanged(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(reviewRoute(idKRSK07), http.StatusConflict,
		`{"success":false,"error":{"code":"KAZ_STA_033","message":"changed","errorValues":{"riskId":"`+idKRSK07+`","version":"6"}}}`)
	_, _, err := runCLI(t, `{"reviewedOn": "2026-12-09", "outcome": "CHANGED", "note": "x", "nextReviewOn": "2027-01-09"}`,
		"kazan", "compliance", "risk", "review", "add", "KRSK-07")
	if err == nil || err.Error() != "risk KRSK-07 changed since you read it (now version 6), run get again" {
		t.Errorf("err = %v", err)
	}
}

func TestRiskReviewAddJSONIsThePost(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond(reviewRoute(idKRSK07), http.StatusCreated, one(krsk07Reviewed()))
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	in := `{"reviewedOn": "2026-12-09", "outcome": "CHANGED", "note": "Likelihood lowered", "nextReviewOn": "2027-06-09"}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "risk", "review", "add", "KRSK-07"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	if out := buf.String(); !strings.Contains(out, `"version": 5`) || !strings.Contains(out, `"reviews": [`) {
		t.Errorf("out %s", out)
	}
}

func TestRiskReviewAddRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "risk", "review", "add", "KRSK-07"}
	assertWriteRefused(t, `{"reviewedOn": "2026-12-09", "comment": "x"}`, `unknown field "comment"`, args...)
	assertWriteRefused(t, `{"reviewedOn": "2026-12-09", "nextReviewAt": "2027-06-09"}`, `Did you mean "nextReviewOn"?`, args...)
	assertWriteRefused(t, `{"note": "x"`, "stdin is not valid JSON", args...)
	// Approving and accepting the residual risk are the owner's, with risk approve.
	for _, outcome := range []string{`"APPROVED"`, `"RESIDUAL_ACCEPTED"`, `"changed"`, `null`} {
		assertWriteRefused(t, `{"reviewedOn": "2026-12-09", "outcome": `+outcome+`}`,
			"use CHANGED or NO_CHANGE; only the risk's owner approves a risk", args...)
	}
	assertWriteRefused(t, `[{"note": "x"}]`, "stdin must hold one JSON object", args...)
	assertWriteRefused(t, "", "no JSON on stdin", args...)
}

func TestRiskReviewListPrintsTheHistory(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07Reviewed())
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "review", "list", "KRSK-07")
	if err != nil {
		t.Fatal(err)
	}
	want := "REVIEWED    OUTCOME            REVIEWERS                     NEXT REVIEW  NOTE\n" +
		"2026-12-09  RESIDUAL_ACCEPTED  Merthan Tukus, Berkhan Tukus  2027-06-09   " +
		"Residual MEDIUM accepted by the CISO in the weekly ISMS m...\n" +
		"2026-06-01  NO_CHANGE          -                             2026-12-01   Nothing changed\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
}

func TestRiskReviewListJSONIsTheReviews(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07Reviewed())
	out, err := runJSON(t, "kazan", "compliance", "risk", "review", "list", "KRSK-07")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "[\n") || !strings.Contains(out, `"id": "r2"`) || strings.Contains(out, `"key": "KRSK-07"`) {
		t.Errorf("out %s", out)
	}
}

func TestRiskReviewListWithoutReviews(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "review", "list", "KRSK-07")
	if err != nil || out != "No reviews recorded.\n" {
		t.Errorf("out %q err %v", out, err)
	}
	jsonOut, err := runJSON(t, "kazan", "compliance", "risk", "review", "list", "KRSK-07")
	if err != nil || strings.TrimSpace(jsonOut) != "[]" {
		t.Errorf("json %q err %v", jsonOut, err)
	}
}

// --review-overdue asks the API for the risks whose next review has passed or was never set, and
// the table shows both review dates.
func TestRiskListReviewOverdueSendsTheFilter(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?reviewOverdue=true&sortBy=nextReviewOn&sortDirection=ASC", http.StatusOK,
		data(krsk01JSON, krsk07Reviewed()))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--review-overdue", "--sort-by", "nextReviewOn",
		"--sort-dir", "asc")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"APPROVAL  LAST REVIEW  NEXT REVIEW  OWNER          POSITION",
		"DRAFT     -            -            Merthan Tukus  CISO", "APPROVED  2026-12-09   2027-06-09   Merthan Tukus  CISO"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// Without --review-overdue no review filter is sent; IN_REVIEW is an approval filter like the others.
func TestRiskListInReviewSendsOnlyTheApproval(t *testing.T) {
	api := newAPI(t)
	route := "GET " + risksURL + "?approval=IN_REVIEW"
	api.Respond(route, http.StatusOK, data(krsk01JSON))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--approval", "in review"); err != nil {
		t.Fatal(err)
	}
	// The mock answers only that exact query and fails the test on any other.
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestRiskGetPrintsTheReviewDates(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07Reviewed())
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-07")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Last review:     2026-12-09\n", "Next review:     2027-06-09\n"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
}

// The API decides whether a review is overdue; the detail marks the next review day with it.
func TestRiskGetMarksAnOverdueReview(t *testing.T) {
	api := newAPI(t)
	overdue := strings.Replace(krsk07Reviewed(), `"nextReviewOn":"2027-06-09","reviews"`,
		`"nextReviewOn":"2026-12-01","reviewOverdue":true,"reviews"`, 1)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, overdue)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-07")
	if err != nil {
		t.Fatal(err)
	}
	if want := "Next review:     2026-12-01 (overdue)\n"; !strings.Contains(out, want) {
		t.Errorf("out lacks %q:\n%s", want, out)
	}
}

func TestRiskReviewAddHelpListsLiveFields(t *testing.T) {
	newWriteAPI(t)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "review", "add", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`"outcome": "APPROVED" | "RESIDUAL_ACCEPTED" | "CHANGED" | "NO_CHANGE",  (required)`,
		"oba kazan compliance risk review add KRSK-07 <<'EOF'", "oba kazan compliance risk review add KRSK-07 < review.json"} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
}
