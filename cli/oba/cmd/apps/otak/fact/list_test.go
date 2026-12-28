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
