package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// Assets, a risk and an evidence item as the API sends them, every request field included, with
// the default key prefixes.
const (
	idKAST03   = "a0000000-0000-4000-8000-000000000103"
	idKAST04   = "a0000000-0000-4000-8000-000000000104"
	idKRSK07   = "k0000000-0000-4000-8000-000000000107"
	idKEVD03   = "e0000000-0000-4000-8000-000000000103"
	idPRShare  = "0b9d4c1e-0000-4000-8000-000000000207"
	idTicket   = "0b9d4c1e-0000-4000-8000-000000000301"
	kast03JSON = `{"id":"` + idKAST03 + `","key":"KAST-03","number":3,"name":"AKS production cluster","category":"INFRASTRUCTURE",` +
		`"ownerRole":"Kalseer Lead Engineer","location":"Azure West Europe","confidentiality":"HIGH","integrity":"HIGH",` +
		`"availability":"HIGH","criticality":"HIGH","description":null,"status":"ACTIVE","retirementReason":null,` +
		`"risks":[],"controls":[],"version":5,"updatedAt":"2026-12-05T10:00:00Z"}`
	kast04JSON = `{"id":"` + idKAST04 + `","key":"KAST-04","number":4,"name":"Old cloud","category":"THIRD_PARTY_SERVICE",` +
		`"ownerRole":"CISO","location":null,"confidentiality":"HIGH","integrity":"MEDIUM","availability":"LOW",` +
		`"criticality":"MEDIUM","description":"Was the old cloud","status":"RETIRED","retirementReason":"Moved off it",` +
		`"risks":[],"controls":[],"version":2,"updatedAt":"2026-12-05T10:00:00Z"}`
	krsk07JSON = `{"id":"` + idKRSK07 + `","key":"KRSK-07","number":7,"title":"Single source","category":"Configuration",` +
		`"description":null,` + riskOwnerJSON + `"likelihood":4,"impact":4,"score":16,"level":"CRITICAL","treatment":"REDUCTION",` +
		`"treatmentPlan":null,"residualLevel":"MEDIUM","status":"CONTROLLED","approval":"APPROVED","approvedOn":"2026-11-18",` +
		`"approvedBy":"CISO and CEO","acceptanceJustification":null,` +
		`"assets":[{"id":"` + idKAST03 + `","key":"KAST-03","name":"AKS production cluster","criticality":"HIGH"}],` +
		`"requirements":[],"controls":[],"vulnerabilities":[],"assetIds":["` + idKAST03 + `"],"controlIds":[],` +
		`"vulnerabilityIds":[],"version":4,"updatedAt":"2026-12-05T10:00:00Z"}`
	kevd03JSON = `{"id":"` + idKEVD03 + `","key":"KEVD-03","number":3,"title":"Logs outside the cluster","description":null,` +
		`"type":"PULL_REQUEST","pullRequestId":"` + idPRShare + `","ticketId":null,"backupRunId":null,"collectedAt":"2026-12-05",` +
		`"collectedById":null,"collectedByFirstName":null,"collectedByLastName":null,"validUntil":null,"controls":[],` +
		`"controlIds":[],"version":6,"updatedAt":"2026-12-05T10:00:00Z"}`
)

// The ids of the risk and evidence fixtures are read by id after the key finds them.

func one(item string) string {
	return `{"data":` + item + `}`
}

// assertWriteRefused runs a create or update that must fail with want before any call.
func assertWriteRefused(t *testing.T, stdin, want string, args ...string) {
	t.Helper()
	api := newWriteAPI(t)
	_, _, err := runCLI(t, stdin, args...)
	if err == nil || !strings.Contains(err.Error(), want) {
		t.Fatalf("err = %v, want %q", err, want)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestAssetCreateSendsStdinUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+assetsURL, http.StatusCreated, one(kast03JSON))
	in := `{"name": "AKS production cluster", "category": "INFRASTRUCTURE", "ownerRole": "Kalseer Lead Engineer",
	  "confidentiality": "HIGH", "integrity": "HIGH", "availability": "HIGH"}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "asset", "create")
	if err != nil || out != `Created asset KAST-03 "AKS production cluster" (`+idKAST03+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"name":"AKS production cluster","category":"INFRASTRUCTURE","ownerRole":"Kalseer Lead Engineer",` +
		`"confidentiality":"HIGH","integrity":"HIGH","availability":"HIGH"}`
	if body := api.Request("POST " + assetsURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestAssetCreateRefusals(t *testing.T) {
	assertWriteRefused(t, `{"name": "X", "owner": "CISO"}`, `unknown field "owner"`,
		"kazan", "compliance", "asset", "create")
	assertWriteRefused(t, `{"name": "X"`, "stdin is not valid JSON", "kazan", "compliance", "asset", "create")
	assertWriteRefused(t, `{}`, "unknown flag: --integrity", "kazan", "compliance", "asset", "create", "--integrity", "high")
}

func TestAssetUpdatePartialKeepsTheOtherFields(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusOK, one(kast03JSON))
	out, _, err := runCLI(t, `{"version": 5, "availability": "MEDIUM", "location": null}`, "kazan", "compliance", "asset", "update", "kast-03")
	if err != nil || out != `Updated asset KAST-03 "AKS production cluster" (`+idKAST03+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"availability":"MEDIUM","category":"INFRASTRUCTURE","confidentiality":"HIGH","description":null,` +
		`"integrity":"HIGH","location":null,"name":"AKS production cluster","ownerRole":"Kalseer Lead Engineer",` +
		`"retirementReason":null,"status":"ACTIVE","version":5}`
	if body := api.Request("PUT " + assetsURL + "/" + idKAST03).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestAssetUpdateActiveClearsTheRetirementReason(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(kast04JSON))
	api.Respond("PUT "+assetsURL+"/"+idKAST04, http.StatusOK, one(kast04JSON))
	if _, _, err := runCLI(t, `{"version": 2, "status": "ACTIVE"}`, "kazan", "compliance", "asset", "update", "KAST-04"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + assetsURL + "/" + idKAST04).Body
	if !strings.Contains(body, `"status":"ACTIVE"`) || !strings.Contains(body, `"retirementReason":null`) ||
		!strings.Contains(body, `"description":"Was the old cloud"`) {
		t.Errorf("body = %s", body)
	}
}

func TestAssetUpdateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "asset", "update", "KAST-03"}
	assertWriteRefused(t, `{}`, terminal.ErrNothingToUpdate.Error(), args...)
	assertWriteRefused(t, `{"status": "RETIRED",}`, "stdin is not valid JSON", args...)
	assertWriteRefused(t, `{"retiredReason": "x"}`, `unknown field "retiredReason"`, args...)
}

func TestRiskCreateResolvesAssetFlagsIntoAssetIDs(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(kast04JSON))
	api.Respond("POST "+risksURL, http.StatusCreated, one(krsk07JSON))
	in := `{"title": "Single source", "ownerId": "` + idOwner + `", "likelihood": 4, "impact": 4, "treatment": "REDUCTION",
	  "status": "OPEN", "approval": "DRAFT", "assetIds": ["` + idKAST03 + `"]}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "risk", "create", "--asset", "kast-03,KAST-04")
	if err != nil || out != `Created risk KRSK-07 "Single source" (`+idKRSK07+"), score 16 (CRITICAL)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"approval":"DRAFT","assetIds":["` + idKAST03 + `","` + idKAST04 + `"],"impact":4,"likelihood":4,` +
		`"ownerId":"` + idOwner + `","status":"OPEN","title":"Single source","treatment":"REDUCTION"}`
	if body := api.Request("POST " + risksURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestRiskCreateWithAssetIDsSendsStdinUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+risksURL, http.StatusCreated, one(krsk07JSON))
	in := `{"title":"Single source","ownerId":"` + idOwner + `","likelihood":4,"impact":4,"treatment":"REDUCTION",` +
		`"status":"OPEN","approval":"DRAFT","assetIds":["` + idKAST03 + `"]}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "risk", "create"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST " + risksURL).Body; body != in {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestRiskCreateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "risk", "create"}
	assertWriteRefused(t, `{"title": "Single source", "ownerId": "`+idOwner+`"}`, "a risk needs at least one asset", args...)
	assertWriteRefused(t, `{"title": "Single source", "assetIds": ["`+idKAST03+`"]}`, "a risk needs an owner", args...)
	assertWriteRefused(t, `{"title": "Single source", "ownerRole": "CISO"}`, `unknown field "ownerRole"`, args...)
	assertWriteRefused(t, `"Single source"`, "stdin must hold one JSON object, not a string", args...)
	assertWriteRefused(t, `{}`, "unknown flag: --likelihood", append(args, "--likelihood", "4")...)
}

func TestRiskUpdatePartialKeepsAssetsAndApproval(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond("PUT "+risksURL+"/"+idKRSK07, http.StatusOK, one(krsk07JSON))
	out, _, err := runCLI(t, `{"version": 4, "likelihood": 2}`, "kazan", "compliance", "risk", "update", "KRSK-07")
	if err != nil || out != `Updated risk KRSK-07 "Single source" (`+idKRSK07+"), score 16 (CRITICAL)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"acceptanceJustification":null,"approval":"APPROVED","approvedBy":"CISO and CEO","approvedOn":"2026-11-18",` +
		`"assetIds":["` + idKAST03 + `"],"category":"Configuration","controlIds":[],"description":null,"impact":4,` +
		`"likelihood":2,"ownerId":"` + idOwner + `","residualLevel":"MEDIUM","status":"CONTROLLED","title":"Single source",` +
		`"treatment":"REDUCTION","treatmentPlan":null,"version":4,"vulnerabilityIds":[]}`
	if body := api.Request("PUT " + risksURL + "/" + idKRSK07).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestRiskUpdateDraftClearsTheApproval(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond("PUT "+risksURL+"/"+idKRSK07, http.StatusOK, one(krsk07JSON))
	if _, _, err := runCLI(t, `{"version": 4, "approval": "DRAFT"}`, "kazan", "compliance", "risk", "update", "KRSK-07"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + risksURL + "/" + idKRSK07).Body
	for _, s := range []string{`"approval":"DRAFT"`, `"approvedOn":null`, `"approvedBy":null`, `"likelihood":4`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
}

func TestRiskUpdateAssetFlagWithOnlyTheVersionReplacesTheAssets(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(kast04JSON))
	api.Respond("PUT "+risksURL+"/"+idKRSK07, http.StatusOK, one(krsk07JSON))
	if _, _, err := runCLI(t, `{"version": 4}`, "kazan", "compliance", "risk", "update", "KRSK-07", "--asset", "KAST-04"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + risksURL + "/" + idKRSK07).Body
	if !strings.Contains(body, `"assetIds":["`+idKAST04+`"]`) || !strings.Contains(body, `"approval":"APPROVED"`) {
		t.Errorf("body = %s", body)
	}
}

func TestRiskUpdateEqualValuesSendsNoPut(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	out, _, err := runCLI(t, `{"version": 4, "likelihood": 4, "assetIds": ["`+idKAST03+`"]}`, "kazan", "compliance", "risk", "update", "KRSK-07")
	if err != nil || out != `Nothing to update: risk KRSK-07 "Single source" (`+idKRSK07+") already has these values.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestRiskUpdateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "risk", "update", "KRSK-07"}
	assertWriteRefused(t, `{}`, terminal.ErrNothingToUpdate.Error(), args...)
	assertWriteRefused(t, `{"likelihood": }`, "stdin is not valid JSON", args...)
	assertWriteRefused(t, `{"residual": "LOW"}`, `unknown field "residual"`, args...)
}

func TestEvidenceCreateSendsStdinUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+evidenceURL, http.StatusCreated, one(kevd03JSON))
	in := `{"title":"Logs outside the cluster","type":"PULL_REQUEST","pullRequestId":"` + idPRShare + `","collectedAt":"2026-12-05"}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "evidence", "create")
	if err != nil || out != `Created evidence KEVD-03 "Logs outside the cluster" (`+idKEVD03+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request("POST " + evidenceURL).Body; body != in {
		t.Errorf("body = %s", body)
	}
}

func TestEvidenceCreateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "evidence", "create"}
	assertWriteRefused(t, `{"title": "Logs", "source": "x"}`, `unknown field "source"`, args...)
	assertWriteRefused(t, `{"title": "Logs"`, "stdin is not valid JSON", args...)
	assertWriteRefused(t, `{}`, "unknown flag: --collected-at", append(args, "--collected-at", "2026-12-05")...)
}

func TestEvidenceUpdatePartialKeepsTheSource(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, evidenceURL, "KEVD-03", idKEVD03, kevd03JSON)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD03, http.StatusOK, one(kevd03JSON))
	out, _, err := runCLI(t, `{"version": 6, "validUntil": "2027-03-31"}`, "kazan", "compliance", "evidence", "update", "KEVD-03")
	if err != nil || out != `Updated evidence KEVD-03 "Logs outside the cluster" (`+idKEVD03+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"backupRunId":null,"collectedAt":"2026-12-05","controlIds":[],"description":null,"pullRequestId":"` + idPRShare + `",` +
		`"ticketId":null,"title":"Logs outside the cluster","type":"PULL_REQUEST","validUntil":"2027-03-31","version":6}`
	if body := api.Request("PUT " + evidenceURL + "/" + idKEVD03).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestEvidenceUpdateNewTypeClearsTheOldSource(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, evidenceURL, "KEVD-03", idKEVD03, kevd03JSON)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD03, http.StatusOK, one(kevd03JSON))
	if _, _, err := runCLI(t, `{"version": 6, "type": "TICKET", "ticketId": "`+idTicket+`"}`, "kazan", "compliance", "evidence",
		"update", "KEVD-03"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + evidenceURL + "/" + idKEVD03).Body
	for _, s := range []string{`"type":"TICKET"`, `"ticketId":"` + idTicket + `"`, `"pullRequestId":null`, `"backupRunId":null`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
}

func TestEvidenceUpdateRefusals(t *testing.T) {
	args := []string{"kazan", "compliance", "evidence", "update", "KEVD-03"}
	assertWriteRefused(t, `{}`, terminal.ErrNothingToUpdate.Error(), args...)
	assertWriteRefused(t, `{"validUntil": 2027-03-31}`, "stdin is not valid JSON", args...)
	assertWriteRefused(t, `{"valid_until": "2027-03-31"}`, `unknown field "valid_until"`, args...)
}
