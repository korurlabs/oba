package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// noted is an item of the asset or risk fixtures as an earlier import left it: its description
// is the note of the Kalkan key it came from.
func noted(item, kalkanKey string) string {
	return strings.Replace(item, `"description":null`, `"description":"Kalkan: `+kalkanKey+`"`, 1)
}

// withKey gives an item of the fixtures another id and key, as the API hands out the next number.
func withKey(item, oldID, newID, oldKey, newKey string) string {
	return strings.Replace(strings.Replace(item, oldID, newID, 1), `"key":"`+oldKey+`"`, `"key":"`+newKey+`"`, 1)
}

// assertOnlyReads fails the test when the mock API saw a call other than a GET.
func assertOnlyReads(t *testing.T, calls []string) {
	t.Helper()
	for _, c := range calls {
		if !strings.HasPrefix(c, "GET ") {
			t.Errorf("wrote: %s", c)
		}
	}
}

const assetCSVHeader = "key,name,category,owner,location,confidentiality,integrity,availability,criticality\n"

func TestAssetImportDryRunPrintsTheKalkanToKazanPlan(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data(noted(aksJSON, "BM-03")))
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	path := writeFile(t, "assets.csv", assetCSVHeader+
		"BM-03,AKS production cluster,Infrastructure,ciso@example.com,Azure West Europe,High,High,Medium,High\n"+
		"BM-04,Cloud environment,Third-party service,CISO@example.com,,High,High,High,High\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	want := "update    BM-03 → KAST-03 \"AKS production cluster\": availability\n" +
		"create    BM-04 → new \"Cloud environment\"\n" +
		"2 asset(s): 1 to create, 1 to update, 0 unchanged.\n" +
		"Dry run: nothing was changed.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
	// Both rows name the same owner, case aside, so the members are read once.
	if n := strings.Count(strings.Join(api.Calls(), "\n"), "GET "+membersURL); n != 1 {
		t.Errorf("%d member reads, want 1: %v", n, api.Calls())
	}
}

// Kalkan keys are not kept: a create gets the next Kazan key and the note of its Kalkan key, and
// the run prints the key it got.
func TestAssetImportCreatesWithTheNoteAndPrintsTheKeys(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data())
	kast07 := withKey(cloudJSON, idCloud, "a7", "KAST-04", "KAST-07")
	api.Respond("POST "+assetsURL, http.StatusCreated, `{"data":`+kast07+`}`)
	path := writeFile(t, "assets.csv", "key,name,category,owner,confidentiality,integrity,availability,description\n"+
		"BM-04,Cloud environment,Third-party service,"+idOwner+",High,High,High,The Azure tenant\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "create    BM-04 → new \"Cloud environment\"\n" +
		"1 asset(s): 1 to create, 0 to update, 0 unchanged.\n" +
		"created   BM-04 → KAST-07\n" +
		"Wrote 1 asset(s).\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	if body := api.Request("POST " + assetsURL).Body; !strings.Contains(body, `"description":"The Azure tenant\n\nKalkan: BM-04"`) {
		t.Errorf("POST body = %s", body)
	}
}

func TestAssetImportJSONReportsTheKeyMapping(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data())
	kast07 := withKey(cloudJSON, idCloud, "a7", "KAST-04", "KAST-07")
	api.Respond("POST "+assetsURL, http.StatusCreated, `{"data":`+kast07+`}`)
	path := writeFile(t, "assets.csv", "key,name,category,owner,confidentiality,integrity,availability\n"+
		"BM-04,Cloud environment,Third-party service,"+idOwner+",High,High,High\n"+
		"BM-05,Backups,Third-party service,"+idOwner+",High,High,High\n")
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
	if posts != 2 || !strings.Contains(out, `"applied": 2`) || !strings.Contains(out, `"key": "KAST-07"`) ||
		!strings.Contains(out, `"kalkanKey": "BM-04"`) || !strings.Contains(out, `"id": "a7"`) {
		t.Errorf("posts %d out %s", posts, out)
	}
}

// An unattended run must never change the organization's data by default.
func TestImportWithoutATerminalOrYesWritesNothing(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data(noted(aksJSON, "BM-03")))
	api.Respond("GET "+risksURL, http.StatusOK, data())
	api.Respond("GET "+controlsURL, http.StatusOK, controlsJSON)
	assetsPath := writeFile(t, "assets.csv", "key,name,category,owner,confidentiality,integrity,availability\n"+
		"BM-04,Cloud environment,Third-party service,"+idOwner+",High,High,High\n")
	risksPath := writeFile(t, "risks.csv", riskCSVHeader+
		"R-01,Single source,Configuration,"+idOwner+",4,4,16,REDUCTION,CONTROLLED,MEDIUM,DRAFT,,,,BM-03,KCTL-01,,\n")
	for _, args := range [][]string{
		{"kazan", "compliance", "asset", "import", assetsPath},
		{"kazan", "compliance", "risk", "import", risksPath},
	} {
		_, _, err := runCLI(t, "", args...)
		if err == nil || !strings.Contains(err.Error(), "there is no terminal to confirm on") ||
			!strings.Contains(err.Error(), "pass --yes") {
			t.Errorf("%v: err = %v", args[2], err)
		}
		if _, err := runJSON(t, args...); err == nil || !strings.Contains(err.Error(), "nothing was changed") {
			t.Errorf("%v --json: err = %v", args[2], err)
		}
	}
	assertOnlyReads(t, api.Calls())
}

func TestAssetImportRefusesTheWholeFile(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data())
	path := writeFile(t, "assets.csv", "key,name,category,owner,confidentiality,integrity,availability\n"+
		"BM-01,Fine,Software,"+idOwner+",High,High,High\n"+
		"BM-02,,Software,"+idOwner+",High,High,High\n"+
		"BM-03,Bad,Software,"+idOwner+",High,High,Purple\n")
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--yes")
	if err == nil || !strings.Contains(err.Error(), "2 problem(s)") || !strings.Contains(err.Error(), "line 3: BM-02: name cannot be empty") ||
		!strings.Contains(err.Error(), "line 4: BM-03") {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

// A second run finds the assets of the first by their note and changes nothing.
func TestAssetImportRerunChangesNothing(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data(noted(cloudJSON, "BM-04")))
	path := writeFile(t, "assets.csv", "key,name,category,owner,confidentiality,integrity,availability\n"+
		"BM-04,Cloud environment,Third-party service,"+idOwner+",High,High,High\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "unchanged BM-04 → KAST-04 \"Cloud environment\"\n" +
		"1 asset(s): 0 to create, 0 to update, 1 unchanged.\n" +
		"Nothing to change.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
}

// An asset of the same name without the note, such as one made by hand, is refused before any
// write, also with --yes.
func TestAssetImportRefusesAnAssetWithoutTheNote(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL, http.StatusOK, data(withKey(cloudJSON, idCloud, "a7", "KAST-04", "KAST-07")))
	path := writeFile(t, "assets.csv", "key,name,category,owner,confidentiality,integrity,availability\n"+
		"BM-04,Cloud environment,Third-party service,"+idOwner+",High,High,High\n")
	for _, flag := range []string{"--dry-run", "--yes"} {
		_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, flag)
		if err == nil || !strings.Contains(err.Error(),
			`line 2: "Cloud environment" already exists as KAST-07 without the note "Kalkan: BM-04"`) ||
			!strings.Contains(err.Error(), "nothing was changed") {
			t.Errorf("%s: err = %v", flag, err)
		}
	}
	assertOnlyReads(t, api.Calls())
}

const riskCSVHeader = "kalkan_id,title,category,owner,likelihood,impact,score,treatment,status,residual_level,approval," +
	"approved_on,approved_by,acceptance_justification,assets,controls,description,treatment_plan\n"

// riskImportAPI serves the assets imported from BM-03 and BM-04, the risk imported from R-01 and
// the organization's controls.
func riskImportAPI(t *testing.T) (*clitest.MockAPI, string) {
	t.Helper()
	api := newAPI(t)
	api.Respond("GET "+risksURL, http.StatusOK, data(noted(krsk01JSON, "R-01")))
	api.Respond("GET "+assetsURL, http.StatusOK, data(noted(aksJSON, "BM-03"), noted(cloudJSON, "BM-04")))
	api.Respond("GET "+controlsURL, http.StatusOK, controlsJSON)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	path := writeFile(t, "risks.csv", riskCSVHeader+
		"R-01,Single source,Configuration,ciso@example.com,4,4,16,REDUCTION,CONTROLLED,MEDIUM,DRAFT,,,,BM-03,KCTL-01,,\n"+
		"R-02,Backups untested,Operations,ciso@example.com,3,5,15,REDUCTION,OPEN,,DRAFT,,,,BM-04;BM-03,KCTL-02,,\n")
	return api, path
}

// A risk row's Kalkan asset keys link the assets imported from them, and the risk gets the next
// Kazan key; the control links of a new risk go in one update of the ID the create answers,
// against the version it answered.
func TestRiskImportMapsAssetLinksAndCreatesInOrder(t *testing.T) {
	api, path := riskImportAPI(t)
	created := strings.TrimSuffix(withKey(krsk01JSON, idKRSK01, "k5", "KRSK-01", "KRSK-05"), "}") +
		`,"assetIds":["` + idAKS + `","` + idCloud + `"],"controlIds":[],"vulnerabilityIds":[],"version":0}`
	api.Respond("POST "+risksURL, http.StatusCreated, `{"data":`+created+`}`)
	api.Respond("PUT "+risksURL+"/k5", http.StatusOK, `{"data":`+created+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "unchanged R-01 → KRSK-01 \"Single source\"\n" +
		"create    R-02 → new \"Backups untested\"\n" +
		"  add controls: KCTL-02\n" +
		"2 risk(s): 1 to create, 0 to update, 1 unchanged.\n" +
		"created   R-02 → KRSK-05\n" +
		"Wrote 1 risk(s).\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	post := api.Request("POST " + risksURL).Body
	if !strings.Contains(post, `"assetIds":["`+idCloud+`","`+idAKS+`"]`) || !strings.Contains(post, `"likelihood":3`) ||
		!strings.Contains(post, `"description":"Kalkan: R-02"`) || !strings.Contains(post, `"ownerId":"`+idOwner+`"`) {
		t.Errorf("POST body = %s", post)
	}
	// Both rows name the same owner, so the members are read once.
	if n := strings.Count(strings.Join(api.Calls(), "\n"), "GET "+membersURL); n != 1 {
		t.Errorf("%d member reads, want 1: %v", n, api.Calls())
	}
	put := api.Request("PUT " + risksURL + "/k5").Body
	for _, s := range []string{`"title":"Backups untested"`, `"assetIds":["` + idCloud + `","` + idAKS + `"]`,
		`"controlIds":["` + idBackup + `"]`, `"vulnerabilityIds":[]`, `"version":0`} {
		if !strings.Contains(put, s) {
			t.Errorf("PUT body lacks %s: %s", s, put)
		}
	}
}

func TestRiskImportDryRunWritesNothing(t *testing.T) {
	api, path := riskImportAPI(t)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "import", path, "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "create    R-02 → new \"Backups untested\"\n") || !strings.HasSuffix(out, "Dry run: nothing was changed.\n") {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
}

// A second run finds the risks of the first by their note and changes nothing.
func TestRiskImportRerunChangesNothing(t *testing.T) {
	api, path := riskImportAPI(t)
	krsk05 := `{"id":"k5","key":"KRSK-05","number":5,"title":"Backups untested","category":"Operations",` +
		`"description":"Kalkan: R-02",` + ownerJSON + `"likelihood":3,"impact":5,"score":15,"level":"HIGH",` +
		`"treatment":"REDUCTION","residualLevel":null,"status":"OPEN","approval":"DRAFT","approvedOn":null,"approvedBy":null,` +
		`"assets":[{"id":"` + idAKS + `","key":"KAST-03"},{"id":"` + idCloud + `","key":"KAST-04"}],` +
		`"requirements":[{"id":"` + idA813 + `","code":"A.8.13"}],` +
		`"controls":[{"id":"` + idBackup + `","key":"KCTL-02","name":"Backups tested","outcome":"TODO"}],"vulnerabilities":[]}`
	api.Respond("GET "+risksURL, http.StatusOK, data(noted(krsk01JSON, "R-01"), krsk05))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "unchanged R-01 → KRSK-01 \"Single source\"\n" +
		"unchanged R-02 → KRSK-05 \"Backups untested\"\n" +
		"2 risk(s): 0 to create, 0 to update, 2 unchanged.\n" +
		"Nothing to change.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
}

// A link to a Kalkan key that no imported asset notes fails the dry run, as does a risk without
// an asset, before any write.
func TestRiskImportUnknownAssetKeyFailsTheDryRun(t *testing.T) {
	api, _ := riskImportAPI(t)
	path := writeFile(t, "risks.csv", riskCSVHeader+
		"R-01,No asset,Configuration,ciso@example.com,4,4,16,REDUCTION,OPEN,,DRAFT,,,,,KCTL-01,,\n"+
		"R-03,Unknown asset,Configuration,ciso@example.com,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-03;BM-99,KCTL-01,,\n"+
		"R-04,Partial key,Configuration,ciso@example.com,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-03,KCTL-1,,\n")
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "import", path, "--dry-run")
	if err == nil || !strings.Contains(err.Error(), "line 2: R-01: a risk needs at least one asset") ||
		!strings.Contains(err.Error(), `line 3: R-03: asset BM-99 is not imported: no asset has the note "Kalkan: BM-99"`) ||
		!strings.Contains(err.Error(), "line 4: R-04: control KCTL-1 not found in this organization") {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}
