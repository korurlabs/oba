package fact

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"
)

const (
	listRoute = "GET /otak/facts"
	longText  = "Sample text that is longer than the forty characters of a cell"
)

func TestListReadsEveryPage(t *testing.T) {
	api := newAPI(t)
	api.Respond(listRoute+"?amount=50&page=1", http.StatusOK,
		`{"data":[{"id":"f1","key":"SAMPLE-KEY-A","versions":[`+versionJSON("APPROVED")+`]}],"pagination":{"currentPage":1,"last":false}}`)
	api.Respond(listRoute+"?amount=50&page=2", http.StatusOK,
		`{"data":[{"id":"f2","key":"SAMPLE-KEY-B","versions":[{"id":"v3","key":"SAMPLE-KEY-B","versionNumber":1,"text":"`+longText+`",`+
			`"source":"Sample source","endDate":"2027-06-30","visibility":"PUBLIC","status":"PROPOSED"}]}],"pagination":{"currentPage":2,"last":true}}`)
	flush := captureJSON(t)

	out, _, err := run(t, "", "list")
	if err != nil {
		t.Fatal(err)
	}
	checkCalls(t, api, listRoute, listRoute)
	table, proposals, found := strings.Cut(out, "\nWaiting for approval:\n")
	if !found || strings.Count(table, "KEY  ") != 1 || strings.Count(table, "\n") != 3 {
		t.Fatalf("stdout =\n%s", out)
	}
	if !strings.Contains(table, longText[:40]+"...") || strings.Contains(table, longText) || !strings.Contains(table, idVersion) {
		t.Errorf("table =\n%s", table)
	}
	if !strings.Contains(proposals, "Text\n  "+longText+"\n") || !strings.Contains(proposals, "Source      Sample source\n") ||
		strings.Contains(proposals, "SAMPLE-KEY-A") {
		t.Errorf("proposals =\n%s", proposals)
	}
	var facts []struct {
		Key string `json:"key"`
	}
	if err := json.Unmarshal([]byte(flush()), &facts); err != nil || len(facts) != 2 || facts[1].Key != "SAMPLE-KEY-B" {
		t.Errorf("json facts = %v, err = %v", facts, err)
	}
}

func TestListWithoutProposalsOrFacts(t *testing.T) {
	api := newAPI(t)
	api.Respond(listRoute, http.StatusOK, `{"data":[{"id":"f1","key":"SAMPLE-KEY-A","versions":[`+versionJSON("APPROVED")+`]}]}`)
	if out, _, err := run(t, "", "list"); err != nil || strings.Contains(out, "Waiting for approval") || !strings.Contains(out, idVersion) {
		t.Errorf("err = %v, stdout =\n%s", err, out)
	}
	api.Respond(listRoute, http.StatusOK, `{"data":[]}`)
	if out, _, err := run(t, "", "list"); err != nil || out != "No facts.\n" {
		t.Errorf("err = %v, stdout = %q", err, out)
	}
}

// A refusal on a later page prints nothing of the pages before it.
func TestListRefusalPrintsNoPartialTable(t *testing.T) {
	api := newAPI(t)
	api.Respond(listRoute+"?amount=50&page=1", http.StatusOK,
		`{"data":[{"id":"f1","key":"SAMPLE-KEY-A","versions":[`+versionJSON("APPROVED")+`]}],"pagination":{"currentPage":1,"last":false}}`)
	api.Respond(listRoute+"?amount=50&page=2", http.StatusForbidden, refusedJSON)
	out, errOut, err := run(t, "", "list")
	checkFailure(t, out, errOut, err, 3, "ORG_SEC_003")
}

// listed is one page that holds SAMPLE-KEY-A with a proposed and an approved version.
func listed() string {
	return `{"data":[{"id":"f1","key":"SAMPLE-KEY-A","versions":[` + versionJSON("PROPOSED") + `,` + versionJSON("APPROVED") + `]}]}`
}

// The routes of these tests hold the whole query and the bare path has none, so a filter that is
// missing, extra or misspelled finds no route and fails the test.
func TestListSendsTheFilters(t *testing.T) {
	const unfiltered = "amount=50&page=1"
	for _, tt := range []struct {
		name, query string
		args        []string
	}{
		{"status in lower case", "amount=50&page=1&status=APPROVED", []string{"--status", "approved"}},
		{"status with space around it", "amount=50&page=1&status=PROPOSED", []string{"--status", " Proposed "}},
		{"status in upper case", "amount=50&page=1&status=RETIRED", []string{"--status", "RETIRED"}},
		{"ends today", "amount=50&endsWithinDays=0&page=1", []string{"--ends-within-days", "0"}},
		{"ends within 30 days", "amount=50&endsWithinDays=30&page=1", []string{"--ends-within-days", "30"}},
		{"ends within a year", "amount=50&endsWithinDays=365&page=1", []string{"--ends-within-days", "365"}},
		{"ended", "amount=50&ended=true&page=1", []string{"--ended"}},
		{"all filters", "amount=50&ended=true&endsWithinDays=30&page=1&status=PROPOSED",
			[]string{"--status", "proposed", "--ends-within-days", "30", "--ended"}},
		{"no flags", unfiltered, nil},
		{"ended turned off", unfiltered, []string{"--ended=false"}},
		{"empty status", unfiltered, []string{"--status", ""}},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond(listRoute+"?"+tt.query, http.StatusOK, listed())
			out, _, err := run(t, "", append([]string{"list"}, tt.args...)...)
			if err != nil || !strings.Contains(out, idVersion) {
				t.Errorf("err = %v, stdout =\n%s", err, out)
			}
			checkCalls(t, api, listRoute)
		})
	}
}

func TestListKeepsTheFiltersOnEveryPage(t *testing.T) {
	api := newAPI(t)
	api.Respond(listRoute+"?amount=50&ended=true&page=1&status=RETIRED", http.StatusOK,
		`{"data":[{"id":"f1","key":"SAMPLE-KEY-A","versions":[`+versionJSON("RETIRED")+`]}],"pagination":{"currentPage":1,"last":false}}`)
	api.Respond(listRoute+"?amount=50&ended=true&page=2&status=RETIRED", http.StatusOK,
		`{"data":[],"pagination":{"currentPage":2,"last":true}}`)
	if _, _, err := run(t, "", "list", "--status", "retired", "--ended"); err != nil {
		t.Fatal(err)
	}
	checkCalls(t, api, listRoute, listRoute)
}

// With OBA_TOKEN, connecting reads /users/me; a wrong filter value is refused before that too.
func TestListWrongFilterMakesNoCall(t *testing.T) {
	for _, tt := range []struct {
		name, want string
		args       []string
	}{
		{"rejected", `unknown status "rejected"; allowed: PROPOSED, APPROVED, RETIRED`, []string{"--status", "rejected"}},
		{"ended", `unknown status "ended"; allowed: PROPOSED, APPROVED, RETIRED`, []string{"--status", "ended"}},
		{"days below 0", "--ends-within-days must be between 0 and 365, got -1", []string{"--ends-within-days", "-1"}},
		{"days above 365", "--ends-within-days must be between 0 and 365, got 366", []string{"--ends-within-days", "366"}},
		{"days not a number", `invalid argument "soon" for "--ends-within-days" flag`, []string{"--ends-within-days", "soon"}},
	} {
		for _, token := range []string{"", "oat_sample"} {
			t.Run(tt.name+" token "+token, func(t *testing.T) {
				api := newAPI(t)
				t.Setenv("OBA_API_URL", api.URL())
				t.Setenv("OBA_TOKEN", token)
				out, errOut, err := run(t, "", append([]string{"list"}, tt.args...)...)
				checkFailure(t, out, errOut, err, 1, tt.want)
				checkNoRequest(t, api)
			})
		}
	}
}

func TestListFilterThatMatchesNothing(t *testing.T) {
	api := newAPI(t)
	api.Respond(listRoute+"?amount=50&ended=true&page=1", http.StatusOK, `{"data":[]}`)
	if out, _, err := run(t, "", "list", "--ended"); err != nil || out != "No facts.\n" {
		t.Errorf("err = %v, stdout = %q", err, out)
	}
}

// A filter selects facts, not versions: every version of a match is printed, whatever its status.
func TestListPrintsEveryVersionOfAMatch(t *testing.T) {
	api := newAPI(t)
	api.Respond(listRoute+"?amount=50&page=1&status=APPROVED", http.StatusOK, listed())
	out, _, err := run(t, "", "list", "--status", "APPROVED")
	table, proposals, found := strings.Cut(out, "\nWaiting for approval:\n")
	if err != nil || !found || !strings.Contains(table, "PROPOSED") || !strings.Contains(table, "APPROVED") ||
		!strings.Contains(proposals, "Status      PROPOSED\n") {
		t.Errorf("err = %v, stdout =\n%s", err, out)
	}
}

func TestListRefusedByTheAPI(t *testing.T) {
	for _, tt := range []struct{ name, body, code string }{
		{"guest", refusedJSON, "ORG_SEC_003"},
		{"agent token", agentJSON, "AGT_SEC_002"},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond(listRoute+"?amount=50&page=1", http.StatusForbidden, tt.body)
			out, errOut, err := run(t, "", "list")
			checkFailure(t, out, errOut, err, 3, tt.code)
		})
	}
}

func TestListHelpSaysWhoReadsAndWhatCounts(t *testing.T) {
	api := newAPI(t)
	out, _, err := run(t, "", "list", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"Needs the MEMBER role", "There is no status REJECTED or ENDED", "oba otak fact get <key>"} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
	checkNoRequest(t, api)
}
