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

func writeCSV(t *testing.T, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), "mapping.csv")
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

// mappingAPI serves the controls and the requirements of every framework, where KCTL-02 is linked
// to A.8.13 and KCTL-01 to the NIS2 requirement; it returns the update route of KCTL-01.
func mappingAPI(t *testing.T) (*clitest.MockAPI, string) {
	t.Helper()
	api := newAPI(t)
	api.Respond("GET "+requirementsURL, http.StatusOK, allRequirementsJSON)
	return api, controlRoute("PUT", idMFA, "")
}

// mfaUpdateBody is the control update of KCTL-01 that links it to A.5.16 and keeps its NIS2 link:
// its fields, version and ids of other frameworks as its detail has them, then the file's ISO ids;
// outcome and status null so the API keeps them.
const mfaUpdateBody = `{"name":"MFA enforced","description":"Why","expected":"Every account signs in with MFA","weight":10,` +
	`"category":"IDENTITY","outcome":null,"status":null,"requirementIds":["` + idNIS2 + `","` + idA516 + `"],"assetIds":[],"version":3}`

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
	api.Respond(put, http.StatusOK, `{"data":`+strings.Replace(mfaJSON, `"version":3`, `"version":4`, 1)+`}`)
	out, err := runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV), "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if body := api.Request(put).Body; body != mfaUpdateBody {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL,
		controlRoute("GET", idMFA, ""), put}) {
		t.Errorf("calls = %v", calls)
	}
	for _, want := range []string{`"dryRun": false`, `"applied": 1`, `"changedControls": 1`, `"skipped": 1`, `"isoId": "6.1.3"`} {
		if !strings.Contains(out, want) {
			t.Errorf("json lacks %s:\n%s", want, out)
		}
	}
}

func TestMappingImportWithoutTerminalOrYesWritesNothing(t *testing.T) {
	for name, json := range map[string]bool{"no terminal": false, "json": true} {
		t.Run(name, func(t *testing.T) {
			api, _ := mappingAPI(t)
			var err error
			if json {
				// A terminal does not count with --json: there is nobody to answer the question.
				clitest.FakeTerminal(t, &stdinIsTerminal, true)
				_, err = runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV))
			} else {
				_, _, err = runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV))
			}
			if err == nil || !strings.Contains(err.Error(), "pass --yes to write them") ||
				!strings.HasPrefix(err.Error(), "1 control(s) would be written") {
				t.Errorf("err = %v", err)
			}
			if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL}) {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestMappingImportPlansRemovalForControlsNotInTheFile(t *testing.T) {
	api, mfaPut := mappingAPI(t)
	api.Respond(mfaPut, http.StatusOK, `{"data":`+mfaJSON+`}`)
	put := controlRoute("PUT", idBackup, "")
	api.Respond(put, http.StatusOK, `{"data":`+backupJSON+`}`)
	csv := "control_key,iso_id,confidence\nKCTL-01,A.5.16,high\n"
	out, _, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, csv), "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	want := "KCTL-01 \"MFA enforced\": change\n" +
		"  add:    A.5.16\n" +
		"KCTL-02 \"Backups tested\": change (not in the file, so its links in the framework are removed)\n" +
		"  remove: A.8.13\n" +
		"2 control(s), 2 to change: 1 link(s) to add, 1 to remove, 0 unchanged; 0 control(s) and 0 row(s) skipped.\n" +
		"Dry run: nothing was changed.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	if _, err := runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, csv), "--yes"); err != nil {
		t.Fatal(err)
	}
	want = `{"name":"Backups tested","description":null,"expected":"A restore ran this quarter","weight":5,"category":null,` +
		`"outcome":null,"status":null,"requirementIds":[],"assetIds":[],"version":7}`
	if body := api.Request(put).Body; body != want {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls[len(calls)-4:], []string{controlRoute("GET", idMFA, ""), mfaPut,
		controlRoute("GET", idBackup, ""), put}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestMappingImportRerunWritesNothing(t *testing.T) {
	api := newAPI(t)
	linked := strings.Replace(a516JSON, `"controls":[]`, `"controls":[{"id":"`+idMFA+`","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}]`, 1)
	api.Respond("GET "+requirementsURL, http.StatusOK, `{"data":[`+linked+`,`+a813JSON+`,`+nis2JSON+`]}`)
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
	api, _ := mappingAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV), "--framework", "DORA")
	if err == nil || !strings.Contains(err.Error(), "KAZ_NOT_025: framework DORA not found") {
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
	api.Respond(put, http.StatusOK, `{"data":`+mfaJSON+`}`)
	csv := "control_key,iso_id,confidence\nKCTL-01,A.5.16,high\nKCTL-02,7.5,medium\n"
	out, err := runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, csv), "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL,
		controlRoute("GET", idMFA, ""), put}) {
		t.Errorf("calls = %v", calls)
	}
	if !strings.Contains(out, `"skippedControls": 1`) || !strings.Contains(out, `"controlKey": "KCTL-02"`) {
		t.Errorf("json:\n%s", out)
	}
}

func TestMappingImportStaleVersionStopsWithReloadHint(t *testing.T) {
	api, put := mappingAPI(t)
	api.Respond(put, http.StatusConflict, staleJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV), "--yes")
	if err == nil || !strings.HasPrefix(err.Error(), staleMessage+" (0 control(s) were written before the failure)") {
		t.Errorf("err = %v", err)
	}
}

// The detail is read just before the write; when it already holds the new set, nothing is sent.
func TestMappingImportSkipsControlWhoseDetailHasTheSet(t *testing.T) {
	api, put := mappingAPI(t)
	linked := strings.Replace(mfaJSON, `["`+idNIS2+`"]`, `["`+idA516+`","`+idNIS2+`"]`, 1)
	api.Respond(controlRoute("GET", idMFA, ""), http.StatusOK, `{"data":`+linked+`}`)
	out, err := runJSON(t, "kazan", "compliance", "mapping", "import", writeCSV(t, mappingCSV), "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, "GET " + controlsURL,
		controlRoute("GET", idMFA, "")}) {
		t.Errorf("calls = %v (update %s)", calls, put)
	}
	if !strings.Contains(out, `"applied": 0`) {
		t.Errorf("json:\n%s", out)
	}
}
