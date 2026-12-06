package compliance

import (
	"net/http"
	"reflect"
	"strings"
	"testing"
)

func TestRequirementGetByKeyAndFramework(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "iso27001:2022/a.8.13", "--framework", "ISO27001:2022")
	if err != nil || !strings.HasPrefix(out, "Code:          A.8.13\n") {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestApplicabilitySetByIDWithFramework(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	route := "PUT " + requirementsURL + "/" + idA516 + "/applicability"
	api.Respond(route, http.StatusOK, `{"data":`+a516JSON+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "applicability", "set", idA516,
		"--applicable=true", "--framework", "ISO27001:2022")
	if err != nil || out != "Requirement A.5.16 Identity management: applicable yes\n" {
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

func TestRequirementListSendsFilters(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+"?applicable=false&search=backup", http.StatusOK, `{"data":[`+a8130JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "list", "--search", " backup ", "--applicable=false")
	if err != nil {
		t.Fatal(err)
	}
	want := "CODE     TITLE           THEME          APPLICABLE  STATUS          CONTROLS  JUSTIFICATION\n" +
		"A.8.130  Not a real one  TECHNOLOGICAL  no          NOT_APPLICABLE  -         No\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

// The only route is the one with the exact frameworkKey query, so any other query fails the test.
func TestRequirementListSendsFrameworkKey(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, `{"data":[`+a516JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "list", "--framework", " ISO27001:2022 ")
	if err != nil || !strings.Contains(out, "A.5.16  Identity management") {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestRequirementListJSON(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	out, err := runJSON(t, "kazan", "compliance", "requirement", "list")
	if err != nil || !strings.Contains(out, `"code": "A.8.13"`) || !strings.Contains(out, `"key": "KCTL-02"`) {
		t.Errorf("out %s err %v", out, err)
	}
}

func TestApplicabilitySetExcludes(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	route := "PUT " + requirementsURL + "/" + idA813 + "/applicability"
	api.Respond(route, http.StatusOK, `{"data":`+strings.Replace(strings.Replace(a813JSON,
		`"applicable":true,"justification":null`, `"applicable":false,"justification":"Stateless"`, 1), `"PARTIALLY_IMPLEMENTED"`, `"NOT_APPLICABLE"`, 1)+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "applicability", "set", "a.8.13",
		"--applicable=false", "--justification", " Stateless ")
	if err != nil || out != "Requirement A.8.13 Information backup: applicable no (Stateless)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(route).Body; body != `{"applicable":false,"justification":"Stateless"}` {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, route}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestApplicabilitySetJSONIsThePut(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	api.Respond("PUT "+requirementsURL+"/"+idA516+"/applicability", http.StatusOK, `{"data":`+a516JSON+`}`)
	out, err := runJSON(t, "kazan", "compliance", "requirement", "applicability", "set", "A.5.16", "--applicable=true")
	if err != nil || !strings.HasPrefix(out, "{\n  \"id\": \""+idA516+"\"") {
		t.Errorf("out %s err %v", out, err)
	}
	if body := api.Request("PUT " + requirementsURL + "/" + idA516 + "/applicability").Body; body != `{"applicable":true}` {
		t.Errorf("body = %s", body)
	}
}

func TestApplicabilitySetRefusals(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	for name, tc := range map[string]struct {
		args []string
		want string
	}{
		"no flag":          {[]string{"A.8.13"}, "--applicable is required"},
		"no justification": {[]string{"A.8.13", "--applicable=false"}, "--justification is required"},
	} {
		t.Run(name, func(t *testing.T) {
			args := append([]string{"kazan", "compliance", "requirement", "applicability", "set"}, tc.args...)
			if _, _, err := runCLI(t, "", args...); err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Errorf("err = %v", err)
			}
		})
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
	// A.8.1 is a prefix of A.8.13 and A.8.130, never a match.
	_, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "applicability", "set", "A.8.1", "--applicable=true")
	if err == nil || err.Error() != "KAZ_NOT_024: requirement A.8.1 not found" {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestRequirementGet(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "get", "a.8.13")
	if err != nil {
		t.Fatal(err)
	}
	want := "Code:          A.8.13\n" +
		"Title:         Information backup\n" +
		"Framework:     ISO27001:2022\n" +
		"Theme:         TECHNOLOGICAL\n" +
		"Applicable:    yes\n" +
		"Status:        PARTIALLY_IMPLEMENTED\n" +
		"Controls:      KCTL-02 Backups tested (TODO)\n" +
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

func TestRequirementListJSONHasDescriptionAndGuidance(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	out, err := runJSON(t, "kazan", "compliance", "requirement", "list")
	if err != nil || !strings.Contains(out, `"description": "Keep restorable copies."`) ||
		!strings.Contains(out, `"guidance": "Run a restore drill each quarter."`) {
		t.Errorf("out %s err %v", out, err)
	}
	table, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "list")
	if err != nil || strings.Contains(table, "restore drill") || strings.Contains(table, "GUIDANCE") {
		t.Errorf("table %s err %v", table, err)
	}
}
