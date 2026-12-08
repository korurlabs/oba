package compliance

import (
	"net/http"
	"reflect"
	"strings"
	"testing"
)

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

func TestRequirementListShowsReasonForInclusion(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, `{"data":[`+withJustification(a516JSON, true, "Single sign-on")+`,`+a8130JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "list")
	if err != nil {
		t.Fatal(err)
	}
	want := "CODE     TITLE                THEME           APPLICABLE  STATUS           CONTROLS  JUSTIFICATION\n" +
		"A.5.16   Identity management  ORGANIZATIONAL  yes         NOT_IMPLEMENTED  -         Single sign-on\n" +
		"A.8.130  Not a real one       TECHNOLOGICAL   no          NOT_APPLICABLE   -         No\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}
