package compliance

import (
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	assetsURL   = "/kazan/compliance/assets"
	risksURL    = "/kazan/compliance/risks"
	evidenceURL = "/kazan/compliance/evidence"
	idAKS       = "a0000000-0000-4000-8000-000000000003"
	idCloud     = "a0000000-0000-4000-8000-000000000004"
	idKRSK01    = "k0000000-0000-4000-8000-000000000001"
	idOwner     = "0b9d4c1e-0000-4000-8000-000000000501"
	idCEO       = "0b9d4c1e-0000-4000-8000-000000000502"
	// ownerJSON is the owner of the risk and asset fixtures, as their details and lists name it.
	ownerJSON   = `"owner":{"id":"` + idOwner + `","firstName":"Merthan","lastName":"Tukus"},"ownerPositions":["CISO"],`
	membersURL  = "/organizations/" + clitest.OrgIDAcme + "/members"
	membersJSON = `{"data":[{"id":"m1","userId":"` + idOwner + `","email":"ciso@example.com","role":"OWNER","status":"ACTIVE"},` +
		`{"id":"m2","userId":"` + idCEO + `","email":"ceo@example.com","role":"ADMIN","status":"ACTIVE"}]}`
	idKEVD01 = "e0000000-0000-4000-8000-000000000001"
	aksJSON  = `{"id":"` + idAKS + `","key":"KAST-03","number":3,"name":"AKS production cluster","category":"INFRASTRUCTURE",` +
		ownerJSON + `"location":"Azure West Europe","confidentiality":"HIGH","integrity":"HIGH",` +
		`"availability":"HIGH","criticality":"HIGH","description":null,"status":"ACTIVE","retirementReason":null,` +
		`"risks":[{"id":"` + idKRSK01 + `","key":"KRSK-01","title":"Single source","level":"CRITICAL"}]}`
	cloudJSON = `{"id":"` + idCloud + `","key":"KAST-04","number":4,"name":"Cloud environment","category":"THIRD_PARTY_SERVICE",` +
		ownerJSON + `"location":null,"confidentiality":"HIGH","integrity":"HIGH","availability":"HIGH",` +
		`"criticality":"HIGH","description":null,"status":"ACTIVE","risks":[]}`
	krsk01JSON = `{"id":"` + idKRSK01 + `","key":"KRSK-01","number":1,"title":"Single source","category":"Configuration",` +
		`"description":null,` + ownerJSON + `"likelihood":4,"impact":4,"score":16,"level":"CRITICAL","treatment":"REDUCTION",` +
		`"residualLevel":"MEDIUM","status":"CONTROLLED","approval":"DRAFT","approvedOn":null,"approvedBy":null,` +
		`"assets":[{"id":"` + idAKS + `","key":"KAST-03","name":"AKS production cluster","criticality":"HIGH"}],` +
		`"requirements":[{"id":"` + idA516 + `","key":"ISO27001:2022/A.5.16","code":"A.5.16","title":"Identity management"}],` +
		`"controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}],"vulnerabilities":[]}`
	kevd01JSON = `{"id":"` + idKEVD01 + `","key":"KEVD-01","number":1,"title":"Logs outside the cluster","type":"FILE",` +
		`"collectedAt":"2026-12-05","validUntil":null,"controls":[]}`
)

// krsk01Detail and kevd01Detail are the details of KRSK-01 and KEVD-01, as GET by id and every
// write answer them: the list row with the stored link sets and the version.
func krsk01Detail() string {
	return strings.TrimSuffix(krsk01JSON, "}") + `,"assetIds":["` + idAKS + `"],"controlIds":["` + idMFA + `"],` +
		`"vulnerabilityIds":[],"version":2}`
}

func kevd01Detail() string {
	return strings.TrimSuffix(kevd01JSON, "}") + `,"controlIds":[],"version":1}`
}

func data(items ...string) string {
	return `{"data":[` + strings.Join(items, ",") + `]}`
}

// serveItem answers the exact key filter of the list at listURL with item, and the read of item by
// id with its detail, as a key resolves: the key finds the row, the id reads the detail.
func serveItem(api *clitest.MockAPI, listURL, key, id, item string) {
	api.Respond("GET "+listURL+"?key="+key, http.StatusOK, data(item))
	api.Respond("GET "+listURL+"/"+id, http.StatusOK, `{"data":`+item+`}`)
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
	api.Respond("GET "+assetsURL+"?amount=25&category=THIRD_PARTY_SERVICE&page=1&sortBy=updatedAt&sortDirection=DESC&status=ACTIVE",
		http.StatusOK, data(cloudJSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--category", "third-party service",
		"--status", "active", "--sort-by", "updatedAt", "--sort-dir", "desc")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY      NAME               CATEGORY             OWNER          C     I     A     CRITICALITY  STATUS  SOURCE  REVIEW  " +
		"MISSING  PART OF  PARTS  ID\n" +
		"KAST-04  Cloud environment  THIRD_PARTY_SERVICE  Merthan Tukus  HIGH  HIGH  HIGH  HIGH         ACTIVE  -       -       " +
		"-        -        -      " + idCloud + "\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

// foundJSON is a discovered asset not in scope yet: no key, owner or C/I/A levels.
const foundJSON = `{"id":"a0000000-0000-4000-8000-000000000010","key":null,"number":null,"name":"prod-vault",` +
	`"category":"INFRASTRUCTURE","owner":null,"ownerPositions":[],"location":"Azure westeurope","confidentiality":null,"integrity":null,` +
	`"availability":null,"criticality":null,"status":"ACTIVE","risks":[],"controls":[],"source":"AZURE",` +
	`"discoveryStatus":"NEW","resourceType":"AZURE_KEY_VAULT","version":0}`

// The discovery filters and the page go to the API as its parameter names; a later page is named.
func TestAssetListSendsDiscoveryFiltersAndPage(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?amount=10&discoveryStatus=NEW&page=2&resourceType=AZURE_KEY_VAULT&source=AZURE",
		http.StatusOK, `{"data":[`+foundJSON+`],"pagination":{"currentPage":2,"totalPages":3,"totalElements":21,"pageSize":10}}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--source", "azure", "--discovery-status", "new",
		"--type", "azure_key_vault", "--page", "2", "--amount", "10")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"-    prod-vault  INFRASTRUCTURE  -      -  -  -  -            ACTIVE  AZURE   NEW",
		"Page 2 of 3 (21 assets). Use --page for more."} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
}

// The page bounds of the API are checked before any call.
func TestAssetListRefusesAnAmountOverTheLimit(t *testing.T) {
	api := newAPI(t)
	for _, args := range [][]string{{"--amount", "51"}, {"--amount", "0"}, {"--page", "0"}} {
		_, _, err := runCLI(t, "", append([]string{"kazan", "compliance", "asset", "list"}, args...)...)
		if err == nil {
			t.Errorf("%v: no error", args)
		}
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// --inventory asks the API for the inventory only.
func TestAssetListSendsTheInventoryFilter(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?amount=25&inventory=true&page=1", http.StatusOK,
		`{"data":[`+aksJSON+`],"pagination":{"currentPage":1,"totalPages":1,"totalElements":1,"pageSize":25}}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--inventory"); err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// --missing and --external-id go to the API as its parameters; --part-of resolves the asset by its
// exact key and sends its id.
func TestAssetListSendsTheMissingPartOfAndExternalIDFilters(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	api.Respond("GET "+assetsURL+"?amount=25&externalId=%2Fsubscriptions%2Fs1&missing=true&page=1&partOfAssetId="+idAKS,
		http.StatusOK, data(foundJSON))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--missing", "--part-of", "kast-03",
		"--external-id", " /subscriptions/s1 "); err != nil {
		t.Fatal(err)
	}
	calls := api.Calls()
	if len(calls) != 2 {
		t.Errorf("calls = %v", calls)
	}
}

// A --part-of asset that does not exist exits 2 before the list is read.
func TestAssetListRefusesAnUnknownPartOf(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-99", http.StatusOK, data())
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--part-of", "KAST-99")
	if err == nil || !strings.Contains(err.Error(), "asset KAST-99 not found in this organization") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestAssetListRefusesATooLongExternalID(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--external-id", strings.Repeat("x", 1025))
	if err == nil || !strings.Contains(err.Error(), "--external-id") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// The list marks a missing find, names the asset a find is part of and counts an asset's parts.
func TestAssetListShowsMissingPartOfAndParts(t *testing.T) {
	api := newAPI(t)
	linked := strings.Replace(foundJSON, `"version":0`, `"version":0,"missing":true,"partOf":{"id":"`+idAKS+
		`","key":"KAST-03","name":"AKS production cluster","criticality":"HIGH"}`, 1)
	parent := strings.TrimSuffix(aksJSON, "}") + `,"partCount":3,"missingPartCount":1}`
	api.Respond("GET "+assetsURL+"?amount=25&page=1", http.StatusOK, data(parent, linked))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"-        -        3 (1 missing)  " + idAKS, "yes      KAST-03  -              " + idFound} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
}

// The detail names the asset a find is part of, marks it missing and counts a parent's parts.
func TestAssetGetShowsPartOfMissingAndParts(t *testing.T) {
	api := newAPI(t)
	linked := strings.Replace(foundJSON, `"version":0`, `"version":0,"missing":true,"partOf":{"id":"`+idAKS+
		`","key":"KAST-03","name":"AKS production cluster","criticality":"HIGH"},"partCount":2,"missingPartCount":0`, 1)
	api.Respond("GET "+assetsURL+"/"+idFound, http.StatusOK, `{"data":`+linked+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", idFound)
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Parts:           2\n", "Missing:         yes",
		`Part of:         KAST-03 "AKS production cluster" (` + idAKS + ")"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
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

// risk link sends one update with the risk's fields as stored, every link set (the changed ones
// merged) and the version of the detail.
func TestRiskLinkResolvesExactlyAndReplaces(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-01", idKRSK01, krsk01Detail())
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(cloudJSON))
	api.Respond("GET "+controlsURL+"?key=KCTL-02", http.StatusOK, data(backupRowJSON))
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, data(mfaRowJSON))
	api.Respond("PUT "+risksURL+"/"+idKRSK01, http.StatusOK, `{"data":`+krsk01Detail()+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "link", "KRSK-01", "--asset", "KAST-04",
		"--control", "kctl-02,KCTL-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Linked assets KAST-04; controls KCTL-02, KCTL-01 on risk KRSK-01") {
		t.Errorf("out = %s", out)
	}
	want := `{"title":"Single source","category":"Configuration","description":null,"ownerId":"` + idOwner + `",` +
		`"likelihood":4,"impact":4,"treatment":"REDUCTION","treatmentPlan":null,"residualLevel":"MEDIUM","status":"CONTROLLED",` +
		`"acceptanceJustification":null,` +
		`"assetIds":["` + idAKS + `","` + idCloud + `"],"controlIds":["` + idMFA + `","` + idBackup + `"],` +
		`"vulnerabilityIds":[],"version":2}`
	if body := api.Request("PUT " + risksURL + "/" + idKRSK01).Body; body != want {
		t.Errorf("body = %s", body)
	}
	if n := strings.Count(strings.Join(api.Calls(), "\n"), "PUT "); n != 1 {
		t.Errorf("%d writes, want 1: %v", n, api.Calls())
	}
}

// Links that are all there already write nothing.
func TestRiskLinkOfLinksAlreadyThereWritesNothing(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-01", idKRSK01, krsk01Detail())
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "link", "KRSK-01", "--asset", "KAST-03"); err != nil {
		t.Fatal(err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestRiskUnlinkRefusesTheLastAsset(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-01", idKRSK01, krsk01Detail())
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "unlink", "KRSK-01", "--asset", "KAST-03")
	if err == nil || !strings.Contains(err.Error(), "needs at least one asset") {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestRiskGetPrintsLinks(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-01", idKRSK01, krsk01Detail())
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-01")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{"Likelihood:      4 Likely\n", "Impact:          4 Major\n",
		"Score:           16 (CRITICAL), likelihood × impact\n", "Approved on:     -\n", "Approved by:     -\n", "  KAST-03  HIGH  AKS production cluster",
		"  A.5.16  Identity management", "  KCTL-01  PASS  MFA enforced", "Vulnerabilities: -"} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %q:\n%s", s, out)
		}
	}
	// The controls treat the risk; the requirements they meet follow them.
	if strings.Index(out, "Controls:") > strings.Index(out, "Requirements:") {
		t.Errorf("controls are not printed before the requirements:\n%s", out)
	}
}

// --control names a control by key or id for a write, never by its name, which may change or
// repeat; a key no control has exits 2.
func TestRiskLinkControlResolvesExactly(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-01", idKRSK01, krsk01Detail())
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "link", "KRSK-01", "--control", "MFA enforced")
	if err == nil || !strings.Contains(err.Error(), `--control "MFA enforced" is not a control key, such as KCTL-01, or a control id`) {
		t.Errorf("err = %v", err)
	}
	api.Respond("GET "+controlsURL+"?key=KCTL-09", http.StatusOK, data())
	_, _, err = runCLI(t, "", "kazan", "compliance", "risk", "link", "KRSK-01", "--control", "KCTL-09")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "control KCTL-09 not found in this organization") {
		t.Errorf("err = %v", err)
	}
	api.Respond("GET "+controlsURL, http.StatusOK, controlsJSON)
	api.Respond("PUT "+risksURL+"/"+idKRSK01, http.StatusOK, `{"data":`+krsk01Detail()+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "risk", "unlink", "KRSK-01", "--control", idMFA); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + risksURL + "/" + idKRSK01).Body; !strings.Contains(body, `"controlIds":[]`) {
		t.Errorf("body = %s", body)
	}
}

func TestRiskListControlFiltersByID(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-02", http.StatusOK, data(backupRowJSON))
	api.Respond("GET "+risksURL+"?controlId="+idBackup, http.StatusOK, data(krsk01JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--control", "KCTL-02")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "KRSK-01") {
		t.Errorf("out = %s", out)
	}
}

// An id is read by id, with no list read.
func TestAssetGetByIDReadsTheDetail(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"/"+idAKS, http.StatusOK, `{"data":`+aksJSON+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", idAKS); err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+assetsURL+"/"+idAKS {
		t.Errorf("calls = %v", calls)
	}
}

func TestEvidenceLinkControl(t *testing.T) {
	api := newAPI(t)
	serveItem(api, evidenceURL, "KEVD-01", idKEVD01, kevd01Detail())
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, `{"data":[`+mfaJSON+`]}`)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD01, http.StatusOK, `{"data":`+kevd01Detail()+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "link", "KEVD-01", "--control", "kctl-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Linked controls KCTL-01 on evidence KEVD-01") {
		t.Errorf("out = %s", out)
	}
	want := `{"title":"Logs outside the cluster","description":null,"type":"FILE","pullRequestId":null,"ticketId":null,` +
		`"backupRunId":null,"collectedAt":"2026-12-05","validUntil":null,"controlIds":["` + idMFA + `"],"version":1}`
	if body := api.Request("PUT " + evidenceURL + "/" + idKEVD01).Body; body != want {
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

// A risk changed since the read refuses the link with a message that says so; nothing is written.
func TestRiskLinkOnAStaleVersionSaysTheRiskChanged(t *testing.T) {
	api := newAPI(t)
	serveItem(api, risksURL, "KRSK-01", idKRSK01, krsk01Detail())
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(cloudJSON))
	api.Respond("PUT "+risksURL+"/"+idKRSK01, http.StatusConflict,
		`{"success":false,"error":{"code":"KAZ_STA_033","message":"changed","errorValues":{"riskId":"`+idKRSK01+`","version":"3"}}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "link", "KRSK-01", "--asset", "KAST-04")
	if err == nil || err.Error() != "risk KRSK-01 changed since you read it (now version 3), run get again" {
		t.Errorf("err = %v", err)
	}
}
