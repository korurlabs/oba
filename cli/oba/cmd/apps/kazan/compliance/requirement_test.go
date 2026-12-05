package compliance

import (
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	frameworksURL   = "/kazan/compliance/frameworks"
	requirementsURL = "/kazan/compliance/requirements"
	isoQuery        = "?frameworkKey=ISO27001%3A2022"
	idA516          = "r0000000-0000-4000-8000-000000000516"
	idA813          = "r0000000-0000-4000-8000-000000000813"
	idA8130         = "r0000000-0000-4000-8000-000000008130"
	frameworksJSON  = `{"data":[{"id":"f1","key":"ISO27001:2022","name":"ISO/IEC 27001","version":"2022","publisher":"ISO/IEC",` +
		`"description":null,"readiness":{"requirementCount":93,"applicableCount":90,"notApplicableCount":3,"implementedCount":40,` +
		`"partiallyImplementedCount":10,"notImplementedCount":40,"readinessPercentage":50}}]}`
	a516JSON = `{"id":"` + idA516 + `","key":"ISO27001:2022/A.5.16","frameworkKey":"ISO27001:2022","code":"A.5.16",` +
		`"title":"Identity management","theme":"ORGANIZATIONAL","applicable":true,"justification":null,"status":"NOT_IMPLEMENTED","controls":[]}`
	a813JSON = `{"id":"` + idA813 + `","key":"ISO27001:2022/A.8.13","frameworkKey":"ISO27001:2022","code":"A.8.13",` +
		`"title":"Information backup","description":"Keep restorable copies.","guidance":"Run a restore drill each quarter.",` +
		`"theme":"TECHNOLOGICAL","applicable":true,"justification":null,"status":"PARTIALLY_IMPLEMENTED",` +
		`"controls":[{"id":"` + idBackup + `","key":"KCTL-02","name":"Backups tested","outcome":"TODO"}]}`
	a8130JSON = `{"id":"` + idA8130 + `","key":"ISO27001:2022/A.8.130","frameworkKey":"ISO27001:2022","code":"A.8.130",` +
		`"title":"Not a real one","theme":"TECHNOLOGICAL","applicable":false,"justification":"No","status":"NOT_APPLICABLE","controls":[]}`
	requirementsJSON = `{"data":[` + a516JSON + `,` + a813JSON + `,` + a8130JSON + `]}`
)

func TestFrameworkList(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+frameworksURL, http.StatusOK, frameworksJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "framework", "list")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY            NAME           VERSION  READINESS  APPLICABLE  IMPLEMENTED  PARTIALLY  NOT IMPLEMENTED\n" +
		"ISO27001:2022  ISO/IEC 27001  2022     50%        90/93       40           10         40\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

func TestFrameworkListNoApplicableShowsDash(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+frameworksURL, http.StatusOK,
		`{"data":[{"id":"f1","key":"ISO27001:2022","name":"ISO/IEC 27001","version":"2022","publisher":"ISO/IEC","readiness":{}}]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "framework", "list")
	if err != nil || !strings.Contains(out, "2022     -          0/0") {
		t.Errorf("out %q err %v", out, err)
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

func writeCSV(t *testing.T, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), "mapping.csv")
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

// mappingAPI serves the controls and the ISO requirements, where KCTL-02 is linked to A.8.13.
func mappingAPI(t *testing.T) (*clitest.MockAPI, string) {
	t.Helper()
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	return api, controlRoute("PUT", idMFA, "/requirements")
}

const mappingCSV = "control_key,iso_id,confidence\nKCTL-01,A.5.16,high\nKCTL-01,6.1.3,medium\nKCTL-02,A.8.13,high\n"

func TestMappingImportDryRunWritesNothing(t *testing.T) {
	api, _ := mappingAPI(t)
	out, errOut, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV), "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	want := "KCTL-01 \"MFA enforced\": change\n" +
		"  add:    A.5.16\n" +
		"KCTL-02 \"Backups tested\": unchanged\n" +
		"  keep:   A.8.13\n" +
		"2 control(s), 1 to change: 1 link(s) to add, 0 to remove, 1 unchanged; 0 control(s) and 1 row(s) skipped.\n" +
		"Dry run: nothing was changed.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	if errOut != "Warning: line 3: KCTL-01 6.1.3 skipped: clauses 4 to 10 are not in the catalogue yet\n" {
		t.Errorf("stderr = %q", errOut)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestMappingImportAppliesChangedControlsOnly(t *testing.T) {
	api, put := mappingAPI(t)
	api.Respond(put, http.StatusOK, `{"data":[{"id":"`+idA516+`","key":"ISO27001:2022/A.5.16","code":"A.5.16","title":"Identity management"}]}`)
	out, err := runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV))
	if err != nil {
		t.Fatal(err)
	}
	if body := api.Request(put).Body; body != `{"frameworkKey":"ISO27001:2022","requirementIds":["`+idA516+`"]}` {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL, put}) {
		t.Errorf("calls = %v", calls)
	}
	for _, want := range []string{`"dryRun": false`, `"applied": 1`, `"changedControls": 1`, `"skipped": 1`, `"isoId": "6.1.3"`} {
		if !strings.Contains(out, want) {
			t.Errorf("json lacks %s:\n%s", want, out)
		}
	}
}

func TestMappingImportRerunWritesNothing(t *testing.T) {
	api := newAPI(t)
	linked := strings.Replace(a516JSON, `"controls":[]`, `"controls":[{"id":"`+idMFA+`","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}]`, 1)
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, `{"data":[`+linked+`,`+a813JSON+`]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV))
	if err != nil || !strings.HasSuffix(out, "0 to change: 0 link(s) to add, 0 to remove, 2 unchanged; 0 control(s) and 1 row(s) skipped.\nNothing to change.\n") {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 2 {
		t.Errorf("calls = %v", calls)
	}
}

func TestMappingImportRefusesBadFileBeforeAnyWrite(t *testing.T) {
	api, _ := mappingAPI(t)
	csv := "control_key,iso_id,confidence\nKCTL-01,A.5.16,high\nKCTL-01,A.5.16,low\nKCTL-77,A.8.13,high\nKCTL-02,A.8.1,high\n"
	_, _, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, csv), "--yes")
	want := "the mapping file has 3 problem(s); nothing was changed:\n" +
		"  line 3: KCTL-01 A.5.16 is already on line 2\n" +
		"  line 4: control KCTL-77 not found in this organization\n" +
		`  line 5: "A.8.1" is not a requirement of ISO27001:2022`
	if err == nil || err.Error() != want {
		t.Errorf("err = %v", err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT ") {
			t.Errorf("wrote %s", call)
		}
	}
}

func TestMappingImportUnknownFramework(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+"?frameworkKey=NIS2", http.StatusOK, `{"data":[]}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV), "--framework", "NIS2")
	if err == nil || !strings.Contains(err.Error(), "KAZ_NOT_025: framework NIS2 not found") {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestMappingImportAsksOnATerminal(t *testing.T) {
	api, _ := mappingAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	out, _, err := runCLI(t, "n\n", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV))
	if err != nil || !strings.HasSuffix(out, "Cancelled.\n") {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 2 {
		t.Errorf("calls = %v", calls)
	}
}

func TestMappingImportLeavesControlWithOnlyClauseRowsAlone(t *testing.T) {
	mappingAPI(t)
	csv := "control_key,iso_id,confidence\nKCTL-01,A.5.16,high\nKCTL-02,7.5,medium\nKCTL-02,9.2,low\n"
	out, errOut, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, csv), "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	want := "KCTL-01 \"MFA enforced\": change\n" +
		"  add:    A.5.16\n" +
		"KCTL-02 \"Backups tested\": skipped (clause ids only, links left alone)\n" +
		"1 control(s), 1 to change: 1 link(s) to add, 0 to remove, 0 unchanged; 1 control(s) and 2 row(s) skipped.\n" +
		"Dry run: nothing was changed.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	if !strings.HasSuffix(errOut, "Warning: KCTL-02 skipped: all its rows are clause ids, so its links are left alone\n") {
		t.Errorf("stderr = %q", errOut)
	}
}

func TestMappingImportNeverClearsASkippedControl(t *testing.T) {
	api, put := mappingAPI(t)
	api.Respond(put, http.StatusOK, `{"data":[]}`)
	csv := "control_key,iso_id,confidence\nKCTL-01,A.5.16,high\nKCTL-02,7.5,medium\n"
	out, err := runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, csv), "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL, put}) {
		t.Errorf("calls = %v", calls)
	}
	if !strings.Contains(out, `"skippedControls": 1`) || !strings.Contains(out, `"controlKey": "KCTL-02"`) {
		t.Errorf("json:\n%s", out)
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
