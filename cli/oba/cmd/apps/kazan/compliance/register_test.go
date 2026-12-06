package compliance

import (
	"bytes"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	assetsURL   = "/kazan/compliance/assets"
	risksURL    = "/kazan/compliance/risks"
	evidenceURL = "/kazan/compliance/evidence"
	idAKS       = "a0000000-0000-4000-8000-000000000003"
	idCloud     = "a0000000-0000-4000-8000-000000000004"
	idKRSK01    = "k0000000-0000-4000-8000-000000000001"
	idKEVD01    = "e0000000-0000-4000-8000-000000000001"
	aksJSON     = `{"id":"` + idAKS + `","key":"KAST-03","number":3,"name":"AKS production cluster","category":"INFRASTRUCTURE",` +
		`"ownerRole":"Kalseer Lead Engineer","location":"Azure West Europe","confidentiality":"HIGH","integrity":"HIGH",` +
		`"availability":"HIGH","criticality":"HIGH","description":null,"status":"ACTIVE","retirementReason":null,` +
		`"risks":[{"id":"` + idKRSK01 + `","key":"KRSK-01","title":"Single source","level":"CRITICAL"}]}`
	cloudJSON = `{"id":"` + idCloud + `","key":"KAST-04","number":4,"name":"Cloud environment","category":"THIRD_PARTY_SERVICE",` +
		`"ownerRole":"CISO","location":null,"confidentiality":"HIGH","integrity":"HIGH","availability":"HIGH",` +
		`"criticality":"HIGH","description":null,"status":"ACTIVE","risks":[]}`
	krsk01JSON = `{"id":"` + idKRSK01 + `","key":"KRSK-01","number":1,"title":"Single source","category":"Configuration",` +
		`"description":null,"ownerRole":"CISO","likelihood":4,"impact":4,"score":16,"level":"CRITICAL","treatment":"REDUCTION",` +
		`"residualLevel":"MEDIUM","status":"CONTROLLED","approval":"DRAFT","approvedOn":null,"approvedBy":null,` +
		`"assets":[{"id":"` + idAKS + `","key":"KAST-03","name":"AKS production cluster","criticality":"HIGH"}],` +
		`"requirements":[{"id":"` + idA516 + `","key":"ISO27001:2022/A.5.16","code":"A.5.16","title":"Identity management"}],` +
		`"controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}],"vulnerabilities":[]}`
	kevd01JSON = `{"id":"` + idKEVD01 + `","key":"KEVD-01","number":1,"title":"Logs outside the cluster","type":"FILE",` +
		`"collectedAt":"2026-12-05","validUntil":null,"controls":[]}`
)

func data(items ...string) string {
	return `{"data":[` + strings.Join(items, ",") + `]}`
}

func writeFile(t *testing.T, name, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), name)
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

func TestAssetListSendsFiltersAndSort(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?category=THIRD_PARTY_SERVICE&sortBy=updatedAt&sortDirection=DESC&status=ACTIVE",
		http.StatusOK, data(cloudJSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--category", "third-party service",
		"--status", "active", "--sort-by", "updatedAt", "--sort-dir", "desc")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY      NAME               CATEGORY             OWNER  C     I     A     CRITICALITY  STATUS\n" +
		"KAST-04  Cloud environment  THIRD_PARTY_SERVICE  CISO   HIGH  HIGH  HIGH  HIGH         ACTIVE\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

func TestAssetGetResolvesTheExactKey(t *testing.T) {
	api := newAPI(t)
	// The key filter may answer more than the exact key; only the exact one counts.
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "kast-03")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Key:             KAST-03", "Criticality:     HIGH", "  KRSK-01  CRITICAL  Single source"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
	jsonOut, err := runJSON(t, "kazan", "compliance", "asset", "get", "KAST-03")
	if err != nil || !strings.Contains(jsonOut, `"key": "KAST-03"`) || strings.HasPrefix(strings.TrimSpace(jsonOut), "[") {
		t.Errorf("json %s err %v", jsonOut, err)
	}
}

func TestAssetGetMissingKeyExits2(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-3", http.StatusOK, data())
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "KAST-3")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "such as KAST-03") || !strings.HasPrefix(err.Error(), "KAZ_NOT_027: ") {
		t.Errorf("err = %v", err)
	}
}

func TestListSortByIsCheckedAgainstTheAPIFields(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "list", "--sort-by", "name")
	if err == nil || !strings.Contains(err.Error(), "use one of key, title, type, collectedAt, validUntil, updatedAt") {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestRiskLinkResolvesExactlyAndReplaces(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=KRSK-01", http.StatusOK, data(krsk01JSON))
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(cloudJSON))
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	api.Respond("PUT "+risksURL+"/"+idKRSK01+"/assets", http.StatusOK, `{"data":`+krsk01JSON+`}`)
	api.Respond("PUT "+risksURL+"/"+idKRSK01+"/requirements", http.StatusOK, `{"data":`+krsk01JSON+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "link", "KRSK-01", "--asset", "KAST-04",
		"--requirement", "A.8.13,A.5.16")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Linked assets KAST-04; requirements A.8.13, A.5.16 on risk KRSK-01") {
		t.Errorf("out = %s", out)
	}
	if body := api.Request("PUT " + risksURL + "/" + idKRSK01 + "/assets").Body; body != `{"assetIds":["`+idAKS+`","`+idCloud+`"]}` {
		t.Errorf("assets body = %s", body)
	}
	if body := api.Request("PUT " + risksURL + "/" + idKRSK01 + "/requirements").Body; body !=
		`{"frameworkKey":"ISO27001:2022","requirementIds":["`+idA516+`","`+idA813+`"]}` {
		t.Errorf("requirements body = %s", body)
	}
}

func TestRiskUnlinkRefusesTheLastAsset(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=KRSK-01", http.StatusOK, data(krsk01JSON))
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "unlink", "KRSK-01", "--asset", "KAST-03")
	if err == nil || !strings.Contains(err.Error(), "needs at least one asset") {
		t.Errorf("err = %v", err)
	}
}

func TestRiskGetPrintsLinks(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=KRSK-01", http.StatusOK, data(krsk01JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-01")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Score:           16 (CRITICAL), likelihood 4 × impact 4", "  KAST-03  HIGH  AKS production cluster",
		"  A.5.16  Identity management", "  KCTL-01  PASS  MFA enforced", "Vulnerabilities: -"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
}

func TestEvidenceLinkControl(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+evidenceURL+"?key=KEVD-01", http.StatusOK, data(kevd01JSON))
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, `{"data":[`+mfaJSON+`]}`)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD01+"/controls", http.StatusOK, `{"data":`+kevd01JSON+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "link", "KEVD-01", "--control", "kctl-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Linked controls KCTL-01 on evidence KEVD-01") {
		t.Errorf("out = %s", out)
	}
	if body := api.Request("PUT " + evidenceURL + "/" + idKEVD01 + "/controls").Body; body != `{"controlIds":["`+idMFA+`"]}` {
		t.Errorf("body = %s", body)
	}
}

func TestEvidenceListResolvesTheControl(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, `{"data":[`+mfaJSON+`]}`)
	api.Respond("GET "+evidenceURL+"?controlId="+idMFA+"&type=FILE", http.StatusOK, data(kevd01JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "list", "--control", "KCTL-01", "--type", "file")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "KEVD-01  FILE  2026-12-05  -            -         Logs outside the cluster") {
		t.Errorf("out =\n%s", out)
	}
}

func TestRiskListRequirementNeedsAKnownFramework(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+requirementsURL+"?frameworkKey=NIS2", http.StatusOK, data())
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--requirement", "A.8.13", "--framework", "NIS2")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "framework NIS2 not found") {
		t.Errorf("err = %v", err)
	}
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	api.Respond("GET "+risksURL+"?requirementId="+idA813, http.StatusOK, data(krsk01JSON))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--requirement", "a.8.13"); err != nil {
		t.Fatal(err)
	}
}

func TestRiskLinkReportsWhatWasWrittenBeforeAFailure(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=KRSK-01", http.StatusOK, data(krsk01JSON))
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(cloudJSON))
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	api.Respond("PUT "+risksURL+"/"+idKRSK01+"/assets", http.StatusOK, `{"data":`+krsk01JSON+`}`)
	api.Respond("PUT "+risksURL+"/"+idKRSK01+"/requirements", http.StatusInternalServerError,
		`{"error":{"code":"GEN_500","message":"boom"}}`)
	out, err := runJSONResult(t, "kazan", "compliance", "risk", "link", "KRSK-01", "--asset", "KAST-04", "--requirement", "A.8.13")
	if err == nil || !strings.Contains(err.Error(), "assets KAST-04 were written before the failure") {
		t.Errorf("err = %v", err)
	}
	if !strings.Contains(out, `"key": "KRSK-01"`) {
		t.Errorf("partial json = %s", out)
	}
}

// runJSONResult runs the command with --json and returns the error and what it would print,
// which a failed run prints only when it kept a partial result.
func runJSONResult(t *testing.T, args ...string) (string, error) {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	_, _, runErr := runCLI(t, "", args...)
	if runErr == nil || jsonout.KeptOnFailure() {
		if err := jsonout.Flush(); err != nil {
			t.Fatal(err)
		}
	}
	return buf.String(), runErr
}
