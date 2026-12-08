package compliance

import (
	"net/http"
	"reflect"
	"strings"
	"testing"
)

// The only route is the one with the exact frameworkKey and key query, so any other query fails the test.
func TestRequirementGetByKeyAndFramework(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+isoQuery+"&key=iso27001%3A2022%2Fa.8.13", http.StatusOK, `{"data":[`+a813JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "iso27001:2022/a.8.13", "--framework", "ISO27001:2022")
	if err != nil || !strings.HasPrefix(out, "Code:                  A.8.13\n") {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL}) {
		t.Errorf("calls = %v", calls)
	}
}

// A key is looked up through the key filter; a code reads the whole list, as the other tests show.
func TestRequirementGetByKeySendsKeyFilter(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+"?key=ISO27001%3A2022%2FA.8.13", http.StatusOK, `{"data":[`+a813JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "ISO27001:2022/A.8.13")
	if err != nil || !strings.HasPrefix(out, "Code:                  A.8.13\n") {
		t.Errorf("out %q err %v", out, err)
	}
}

func TestRequirementGetAmbiguousCodeListsIDs(t *testing.T) {
	api := newAPI(t)
	other := strings.NewReplacer(idA813, idA8130, "ISO27001:2022/A.8.13", "OTHER/A.8.13",
		`"frameworkKey":"ISO27001:2022"`, `"frameworkKey":"OTHER"`).Replace(a813JSON)
	api.Respond("GET "+requirementsURL, http.StatusOK, `{"data":[`+a813JSON+`,`+other+`]}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "A.8.13")
	want := "2 requirements have code A.8.13, so it is ambiguous; pass the id, the key or --framework instead:\n" +
		"  " + idA813 + "  ISO27001:2022/A.8.13\n" +
		"  " + idA8130 + "  OTHER/A.8.13"
	if err == nil || err.Error() != want {
		t.Errorf("err = %v", err)
	}
}

func TestRequirementGet(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "a.8.13")
	if err != nil {
		t.Fatal(err)
	}
	want := "Code:                  A.8.13\n" +
		"Title:                 Information backup\n" +
		"Framework:             ISO27001:2022\n" +
		"Theme:                 TECHNOLOGICAL\n" +
		"Applicable:            yes\n" +
		"Status:                PARTIALLY_IMPLEMENTED\n" +
		"Controls:              KCTL-02 Backups tested (TODO)\n" +
		"\nWhat it asks:\n  Keep restorable copies.\n" +
		"\nIn practice:\n  Run a restore drill each quarter.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestRequirementGetJSONIsTheRow(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	out, err := runJSON(t, "kazan", "compliance", "requirement", "get", "A.8.13")
	if err != nil || !strings.HasPrefix(out, "{\n  \"id\": \""+idA813+"\"") ||
		!strings.Contains(out, `"guidance": "Run a restore drill each quarter."`) || strings.Contains(out, "A.5.16") {
		t.Errorf("out %s err %v", out, err)
	}
}

func TestRequirementGetIsExact(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "A.8.1")
	if err == nil || err.Error() != "KAZ_NOT_024: requirement A.8.1 not found" {
		t.Errorf("err = %v", err)
	}
	if _, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get"); err == nil {
		t.Error("no code: want a usage error")
	}
}

func TestRequirementGetShowsReasonForInclusion(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, `{"data":[`+withJustification(a813JSON, true, "Customer data")+`,`+a8130JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "A.8.13")
	if err != nil || !strings.Contains(out, "Applicable:            yes\nReason for inclusion:  Customer data\nStatus:") {
		t.Errorf("out %q err %v", out, err)
	}
	out, _, err = runCLI(t, "", "kazan", "compliance", "requirement", "get", "A.8.130")
	if err != nil || !strings.Contains(out, "Applicable:            no\nJustification:         No\nStatus:") {
		t.Errorf("out %q err %v", out, err)
	}
}
