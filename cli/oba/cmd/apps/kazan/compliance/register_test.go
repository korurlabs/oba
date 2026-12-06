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
	idBM03      = "a0000000-0000-4000-8000-000000000003"
	idBM04      = "a0000000-0000-4000-8000-000000000004"
	idRSK01     = "k0000000-0000-4000-8000-000000000001"
	idBW01      = "e0000000-0000-4000-8000-000000000001"
	bm03JSON    = `{"id":"` + idBM03 + `","key":"BM-03","number":3,"name":"AKS production cluster","category":"INFRASTRUCTURE",` +
		`"ownerRole":"Kalseer Lead Engineer","location":"Azure West Europe","confidentiality":"HIGH","integrity":"HIGH",` +
		`"availability":"HIGH","criticality":"HIGH","description":null,"status":"ACTIVE","retirementReason":null,` +
		`"risks":[{"id":"` + idRSK01 + `","key":"RSK-01","title":"Single source","level":"CRITICAL"}]}`
	bm04JSON = `{"id":"` + idBM04 + `","key":"BM-04","number":4,"name":"Cloud environment","category":"THIRD_PARTY_SERVICE",` +
		`"ownerRole":"CISO","location":null,"confidentiality":"HIGH","integrity":"HIGH","availability":"HIGH",` +
		`"criticality":"HIGH","status":"ACTIVE","risks":[]}`
	rsk01JSON = `{"id":"` + idRSK01 + `","key":"RSK-01","number":1,"title":"Single source","category":"Configuration",` +
		`"ownerRole":"CISO","likelihood":4,"impact":4,"score":16,"level":"CRITICAL","treatment":"REDUCTION",` +
		`"residualLevel":"MEDIUM","status":"CONTROLLED","approval":"DRAFT","approvedOn":null,"approvedBy":null,` +
		`"assets":[{"id":"` + idBM03 + `","key":"BM-03","name":"AKS production cluster","criticality":"HIGH"}],` +
		`"requirements":[{"id":"` + idA516 + `","key":"ISO27001:2022/A.5.16","code":"A.5.16","title":"Identity management"}],` +
		`"controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}],"vulnerabilities":[]}`
	bw01JSON = `{"id":"` + idBW01 + `","key":"BW-01","number":1,"title":"Logs outside the cluster","type":"FILE",` +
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
		http.StatusOK, data(bm04JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--category", "third-party service",
		"--status", "active", "--sort-by", "updatedAt", "--sort-dir", "desc")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY    NAME               CATEGORY             OWNER  C     I     A     CRITICALITY  STATUS\n" +
		"BM-04  Cloud environment  THIRD_PARTY_SERVICE  CISO   HIGH  HIGH  HIGH  HIGH         ACTIVE\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

func TestAssetGetResolvesTheExactKey(t *testing.T) {
	api := newAPI(t)
	// The key filter may answer more than the exact key; only the exact one counts.
	api.Respond("GET "+assetsURL+"?key=BM-03", http.StatusOK, data(bm03JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "bm-03")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Key:             BM-03", "Criticality:     HIGH", "  RSK-01  CRITICAL  Single source"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
	jsonOut, err := runJSON(t, "kazan", "compliance", "asset", "get", "BM-03")
	if err != nil || !strings.Contains(jsonOut, `"key": "BM-03"`) || strings.HasPrefix(strings.TrimSpace(jsonOut), "[") {
		t.Errorf("json %s err %v", jsonOut, err)
	}
}

func TestAssetGetMissingKeyExits2(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?key=BM-3", http.StatusOK, data())
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "BM-3")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "such as BM-03") || !strings.HasPrefix(err.Error(), "KAZ_NOT_027: ") {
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

func TestAssetUpdateSendsRetirementReason(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?key=BM-04", http.StatusOK, data(bm04JSON))
	api.Respond("PUT "+assetsURL+"/"+idBM04, http.StatusOK, `{"data":`+bm04JSON+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "update", "BM-04", "--status", "retired",
		"--retirement-reason", "Moved off Azure"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + assetsURL + "/" + idBM04).Body
	if !strings.Contains(body, `"status":"RETIRED"`) || !strings.Contains(body, `"retirementReason":"Moved off Azure"`) {
		t.Errorf("body = %s", body)
	}
}

func TestAssetCreateChecksBeforeAnyCall(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "create", "--name", "X", "--category", "software",
		"--owner", "CISO", "--confidentiality", "high", "--integrity", "huge", "--availability", "low", "--status", "retired")
	if err == nil || !strings.Contains(err.Error(), `invalid integrity "huge"`) ||
		!strings.Contains(err.Error(), "--retirement-reason is required") {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestAssetImportDryRunWritesNothing(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data(bm03JSON))
	path := writeFile(t, "assets.csv", "key,name,category,owner_role,location,confidentiality,integrity,availability,criticality\n"+
		"BM-03,AKS production cluster,Infrastructure,Kalseer Lead Engineer,Azure West Europe,High,High,Medium,High\n"+
		"BM-04,Cloud environment,Third-party service,CISO,,High,High,High,High\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	want := "update    BM-03 \"AKS production cluster\": availability\n" +
		"create    new (key assigned on create) \"Cloud environment\" (line 3, BM-04 in the file)\n" +
		"2 asset(s): 1 to create, 1 to update, 0 unchanged.\n" +
		"Dry run: nothing was changed.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	for _, c := range api.Calls() {
		if !strings.HasPrefix(c, "GET ") {
			t.Errorf("dry run wrote: %s", c)
		}
	}
}

// The counter behind new keys never reuses a number, so a created asset may get another key than
// the file's; the import takes it from the answer and goes on.
func TestAssetImportTakesTheKeyFromTheCreate(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data())
	bm07 := strings.Replace(strings.Replace(bm04JSON, idBM04, "a7", 1), `"BM-04"`, `"BM-07"`, 1)
	api.Respond("POST "+assetsURL, http.StatusCreated, `{"data":`+bm07+`}`)
	path := writeFile(t, "assets.csv", "key,name,category,owner_role,confidentiality,integrity,availability\n"+
		"BM-04,Cloud environment,Third-party service,CISO,High,High,High\n"+
		"BM-05,Backups,Third-party service,CISO,High,High,High\n")
	out, err := runJSON(t, "kazan", "compliance", "asset", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	posts := 0
	for _, c := range api.Calls() {
		if strings.HasPrefix(c, "POST ") {
			posts++
		}
	}
	if posts != 2 || !strings.Contains(out, `"applied": 2`) || !strings.Contains(out, `"key": "BM-07"`) ||
		!strings.Contains(out, `"sourceId": "BM-04"`) || !strings.Contains(out, `"id": "a7"`) {
		t.Errorf("posts %d out %s", posts, out)
	}
}

func TestAssetImportRefusesTheWholeFile(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, allPrefixesJSON)
	api.Respond("GET "+assetsURL, http.StatusOK, data())
	path := writeFile(t, "assets.csv", "key,name,category,owner_role,confidentiality,integrity,availability\n"+
		"BM-01,Fine,Software,CISO,High,High,High\n"+
		"BM-02,,Software,CISO,High,High,High\n"+
		"BM-03,Bad,Software,CISO,High,High,Purple\n")
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--yes")
	if err == nil || !strings.Contains(err.Error(), "2 problem(s)") || !strings.Contains(err.Error(), "line 3: BM-02") ||
		!strings.Contains(err.Error(), "line 4: BM-03") {
		t.Errorf("err = %v", err)
	}
	for _, c := range api.Calls() {
		if !strings.HasPrefix(c, "GET ") {
			t.Errorf("refused file wrote: %s", c)
		}
	}
}

// A second run of a file whose BM-04 was created as BM-07 is refused before any write, also with --yes.
func TestAssetImportRefusesARerunWithTheOldKey(t *testing.T) {
	api := newAPI(t)
	bm07 := strings.Replace(strings.Replace(bm04JSON, idBM04, "a7", 1), `"BM-04"`, `"BM-07"`, 1)
	api.Respond("GET "+assetsURL, http.StatusOK, data(bm07))
	path := writeFile(t, "assets.csv", "key,name,category,owner_role,confidentiality,integrity,availability\n"+
		"BM-04,Cloud environment,Third-party service,CISO,High,High,High\n")
	for _, flag := range []string{"--dry-run", "--yes"} {
		_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, flag)
		if err == nil || !strings.Contains(err.Error(),
			`line 2: "Cloud environment" already exists as BM-07; put BM-07 in the file instead of BM-04`) ||
			!strings.Contains(err.Error(), "nothing was changed") {
			t.Errorf("%s: err = %v", flag, err)
		}
	}
	for _, c := range api.Calls() {
		if !strings.HasPrefix(c, "GET ") {
			t.Errorf("refused file wrote: %s", c)
		}
	}
}

func TestRiskImportCreatesInOrderAndLinks(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, allPrefixesJSON)
	api.Respond("GET "+risksURL, http.StatusOK, data(rsk01JSON))
	api.Respond("GET "+assetsURL, http.StatusOK, data(bm03JSON, bm04JSON))
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	// RSK-02 to RSK-04 were deleted, so the counter hands out RSK-05; the links go to its ID.
	created := strings.Replace(strings.Replace(rsk01JSON, idRSK01, "k5", 1), `"RSK-01"`, `"RSK-05"`, 1)
	api.Respond("POST "+risksURL, http.StatusCreated, `{"data":`+created+`}`)
	api.Respond("PUT "+risksURL+"/k5/requirements", http.StatusOK, `{"data":`+created+`}`)
	path := writeFile(t, "risks.csv", riskCSVHeader+
		"R-01,Single source,Configuration,CISO,4,4,16,REDUCTION,CONTROLLED,MEDIUM,DRAFT,,,,BM-03,A.5.16,,\n"+
		"R-02,Backups untested,Operations,CISO,3,5,15,REDUCTION,OPEN,,DRAFT,,,,BM-04;BM-03,A.8.13,,\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "unchanged RSK-01 \"Single source\"\n" +
		"create    new (key assigned on create) \"Backups untested\" (line 3, R-02 in the file)\n" +
		"  add requirements: A.8.13\n" +
		"2 risk(s): 1 to create, 0 to update, 1 unchanged.\n" +
		"Wrote 1 risk(s).\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	post := api.Request("POST " + risksURL).Body
	if !strings.Contains(post, `"assetIds":["`+idBM04+`","`+idBM03+`"]`) || !strings.Contains(post, `"likelihood":3`) {
		t.Errorf("POST body = %s", post)
	}
	put := api.Request("PUT " + risksURL + "/k5/requirements").Body
	if put != `{"frameworkKey":"ISO27001:2022","requirementIds":["`+idA813+`"]}` {
		t.Errorf("PUT body = %s", put)
	}
}

const riskCSVHeader = "kalkan_id,title,category,owner_role,likelihood,impact,score,treatment,status,residual_level,approval," +
	"approved_on,approved_by,acceptance_justification,assets,requirements,description,treatment_plan\n"

func TestRiskImportRefusesARiskWithoutAsset(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, allPrefixesJSON)
	api.Respond("GET "+risksURL, http.StatusOK, data())
	api.Respond("GET "+assetsURL, http.StatusOK, data(bm03JSON))
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	path := writeFile(t, "risks.csv", riskCSVHeader+
		"R-01,No asset,Configuration,CISO,4,4,16,REDUCTION,OPEN,,DRAFT,,,,,A.5.16,,\n"+
		"R-02,Partial code,Configuration,CISO,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-03,A.8.1,,\n")
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "import", path, "--dry-run")
	if err == nil || !strings.Contains(err.Error(), "line 2: R-01: a risk needs at least one asset") ||
		!strings.Contains(err.Error(), `line 3: R-02: "A.8.1" is not a requirement of ISO27001:2022`) {
		t.Errorf("err = %v", err)
	}
}

func TestRiskLinkResolvesExactlyAndReplaces(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=RSK-01", http.StatusOK, data(rsk01JSON))
	api.Respond("GET "+assetsURL+"?key=BM-04", http.StatusOK, data(bm04JSON))
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	api.Respond("PUT "+risksURL+"/"+idRSK01+"/assets", http.StatusOK, `{"data":`+rsk01JSON+`}`)
	api.Respond("PUT "+risksURL+"/"+idRSK01+"/requirements", http.StatusOK, `{"data":`+rsk01JSON+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "link", "RSK-01", "--asset", "BM-04",
		"--requirement", "A.8.13,A.5.16")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Linked assets BM-04; requirements A.8.13, A.5.16 on risk RSK-01") {
		t.Errorf("out = %s", out)
	}
	if body := api.Request("PUT " + risksURL + "/" + idRSK01 + "/assets").Body; body != `{"assetIds":["`+idBM03+`","`+idBM04+`"]}` {
		t.Errorf("assets body = %s", body)
	}
	if body := api.Request("PUT " + risksURL + "/" + idRSK01 + "/requirements").Body; body !=
		`{"frameworkKey":"ISO27001:2022","requirementIds":["`+idA516+`","`+idA813+`"]}` {
		t.Errorf("requirements body = %s", body)
	}
}

func TestRiskUnlinkRefusesTheLastAsset(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=RSK-01", http.StatusOK, data(rsk01JSON))
	api.Respond("GET "+assetsURL+"?key=BM-03", http.StatusOK, data(bm03JSON))
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "unlink", "RSK-01", "--asset", "BM-03")
	if err == nil || !strings.Contains(err.Error(), "needs at least one asset") {
		t.Errorf("err = %v", err)
	}
}

func TestRiskGetPrintsLinks(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=RSK-01", http.StatusOK, data(rsk01JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "RSK-01")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Score:           16 (CRITICAL), likelihood 4 × impact 4", "  BM-03  HIGH  AKS production cluster",
		"  A.5.16  Identity management", "  KCTL-01  PASS  MFA enforced", "Vulnerabilities: -"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
}

func TestRiskUpdateMergesAndKeepsAssets(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=RSK-01", http.StatusOK, data(rsk01JSON))
	api.Respond("PUT "+risksURL+"/"+idRSK01, http.StatusOK, `{"data":`+rsk01JSON+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "update", "RSK-01", "--likelihood", "2"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + risksURL + "/" + idRSK01).Body
	for _, s := range []string{`"likelihood":2`, `"impact":4`, `"title":"Single source"`, `"residualLevel":"MEDIUM"`,
		`"assetIds":["` + idBM03 + `"]`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
}

func TestEvidenceLinkControl(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+evidenceURL+"?key=BW-01", http.StatusOK, data(bw01JSON))
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, `{"data":[`+mfaJSON+`]}`)
	api.Respond("PUT "+evidenceURL+"/"+idBW01+"/controls", http.StatusOK, `{"data":`+bw01JSON+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "link", "BW-01", "--control", "kctl-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Linked controls KCTL-01 on evidence BW-01") {
		t.Errorf("out = %s", out)
	}
	if body := api.Request("PUT " + evidenceURL + "/" + idBW01 + "/controls").Body; body != `{"controlIds":["`+idMFA+`"]}` {
		t.Errorf("body = %s", body)
	}
}

func TestEvidenceListResolvesTheControl(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, `{"data":[`+mfaJSON+`]}`)
	api.Respond("GET "+evidenceURL+"?controlId="+idMFA+"&type=FILE", http.StatusOK, data(bw01JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "list", "--control", "KCTL-01", "--type", "file")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "BW-01  FILE  2026-12-05  -            -         Logs outside the cluster") {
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
	api.Respond("GET "+risksURL+"?requirementId="+idA813, http.StatusOK, data(rsk01JSON))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--requirement", "a.8.13"); err != nil {
		t.Fatal(err)
	}
}

func TestRiskLinkReportsWhatWasWrittenBeforeAFailure(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?key=RSK-01", http.StatusOK, data(rsk01JSON))
	api.Respond("GET "+assetsURL+"?key=BM-04", http.StatusOK, data(bm04JSON))
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	api.Respond("PUT "+risksURL+"/"+idRSK01+"/assets", http.StatusOK, `{"data":`+rsk01JSON+`}`)
	api.Respond("PUT "+risksURL+"/"+idRSK01+"/requirements", http.StatusInternalServerError,
		`{"error":{"code":"GEN_500","message":"boom"}}`)
	out, err := runJSONResult(t, "kazan", "compliance", "risk", "link", "RSK-01", "--asset", "BM-04", "--requirement", "A.8.13")
	if err == nil || !strings.Contains(err.Error(), "assets BM-04 were written before the failure") {
		t.Errorf("err = %v", err)
	}
	if !strings.Contains(out, `"key": "RSK-01"`) {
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
