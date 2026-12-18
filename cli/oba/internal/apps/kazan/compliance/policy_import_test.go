package compliance

import (
	"bytes"
	"encoding/json"
	"net/http"
	"reflect"
	"strconv"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	kalkanPagesURL = "/kalkan/pages"
	policiesURL    = "/kazan/compliance/policies"
	keyPrefixesURL = "/organizations/" + clitest.OrgIDAcme + "/key-sequences"
	// policyTreeJSON is a Kalkan tree with the policies page, POL-02 before POL-01 as positions may
	// order them, a page below POL-01 (never read: it goes to the trash with POL-01), a page below
	// policies that is no policy, and a page that links to two policies and names a third that has
	// no page; the ISMS page names only KPOL-05, which is no POL key.
	policyTreeJSON = `{"data":[` +
		`{"id":"root","slug":"policies","path":"policies","position":0,"compliance":true,"titles":{"EN":"Policies"},"level":"EDIT"},` +
		`{"id":"isms","slug":"isms","path":"isms","position":1,"compliance":true,"titles":{"EN":"ISMS"},"level":"EDIT"},` +
		`{"id":"p2","parentId":"root","rootId":"root","slug":"POL-02","path":"policies/POL-02","position":0,"compliance":true,"titles":{}},` +
		`{"id":"p1","parentId":"root","rootId":"root","slug":"POL-01","path":"policies/POL-01","position":1,"compliance":true,"titles":{}},` +
		`{"id":"p1a","parentId":"p1","rootId":"root","slug":"annex","path":"policies/POL-01/annex","position":0,"compliance":true,"titles":{}},` +
		`{"id":"idx","parentId":"root","rootId":"root","slug":"index","path":"policies/index","position":2,"compliance":true,"titles":{}},` +
		`{"id":"soa","parentId":"isms","rootId":"isms","slug":"soa","path":"isms/soa","position":0,"compliance":true,"titles":{}}` +
		`]}`
	keyPrefixesJSON = `{"data":[{"kind":"CONTROL","prefix":"KCTL"},{"kind":"POLICY","prefix":"KPOL"},` +
		`{"kind":"VULNERABILITY","prefix":"KVE"}]}`
	noPoliciesJSON = `{"data":[]}`
)

// kalkanPageJSON is the detail of a Kalkan page with its translations, each a locale, a title and
// a body.
func kalkanPageJSON(id, path string, translations ...[3]string) string {
	var trs []string
	for _, tr := range translations {
		title, _ := json.Marshal(tr[1])
		body, _ := json.Marshal(tr[2])
		trs = append(trs, `{"locale":"`+tr[0]+`","title":`+string(title)+`,"body":`+string(body)+`}`)
	}
	return `{"data":{"id":"` + id + `","slug":"x","path":"` + path + `","compliance":true,"version":1,"level":"EDIT",` +
		`"translations":[` + strings.Join(trs, ",") + `]}}`
}

// importOwnerID is the user id of the member the import names as owner of every created policy.
const importOwnerID = "0e1f0000-0000-4000-8000-000000000001"

func policyRowJSON(id, key string, number int, title string) string {
	t, _ := json.Marshal(title)
	return `{"id":"` + id + `","key":"` + key + `","number":` + strconv.Itoa(number) + `,"title":` + string(t) +
		`,"owner":{"id":"` + importOwnerID + `","firstName":"Ada","lastName":"Lovelace"},"ownerPositions":["CISO"]}`
}

// newPolicyImportAPI serves the Kalkan tree with English POL-01 and POL-02, the key prefixes and the
// policies given.
func newPolicyImportAPI(t *testing.T, policies string) (*clitest.MockAPI, *client.Client) {
	t.Helper()
	api := clitest.NewMockAPI(t)
	api.Respond("GET "+kalkanPagesURL, http.StatusOK, policyTreeJSON)
	api.Respond("GET "+kalkanPagesURL+"/root", http.StatusOK, kalkanPageJSON("root", "policies",
		[3]string{"EN", "Policies", "See [POL-01](policies/POL-01)."}))
	api.Respond("GET "+kalkanPagesURL+"/isms", http.StatusOK, kalkanPageJSON("isms", "isms",
		[3]string{"EN", "ISMS", "No references here, only KPOL-05."}))
	api.Respond("GET "+kalkanPagesURL+"/p1", http.StatusOK, kalkanPageJSON("p1", "policies/POL-01",
		[3]string{"TR", "POL-01 Bilgi güvenliği politikası", "Metin"},
		[3]string{"EN", "POL-01: Information security policy", "We protect information."}))
	api.Respond("GET "+kalkanPagesURL+"/p2", http.StatusOK, kalkanPageJSON("p2", "policies/POL-02",
		[3]string{"EN", "POL-02 \u2014 Access control policy", "Access is granted by role."}))
	api.Respond("GET "+kalkanPagesURL+"/idx", http.StatusOK, kalkanPageJSON("idx", "policies/index",
		[3]string{"EN", "Index", "Nothing."}))
	api.Respond("GET "+kalkanPagesURL+"/soa", http.StatusOK, kalkanPageJSON("soa", "isms/soa",
		[3]string{"EN", "SoA", "A.5.1: [policies/POL-02](/policies/POL-02) and POL-02, POL-07."},
		[3]string{"TR", "SoA", "POL-01"}))
	api.Respond("GET "+keyPrefixesURL, http.StatusOK, keyPrefixesJSON)
	api.Respond("GET "+policiesURL, http.StatusOK, policies)
	return api, client.NewWithToken(api.URL(), clitest.OrgIDAcme, "tok")
}

// lookupCalls are the reads of a load: the tree, every page, the key prefixes and the policies.
var lookupCalls = []string{
	"GET /kalkan/pages",
	"GET /kalkan/pages/root", "GET /kalkan/pages/isms", "GET /kalkan/pages/p2", "GET /kalkan/pages/p1",
	"GET /kalkan/pages/idx", "GET /kalkan/pages/soa",
	"GET " + keyPrefixesURL, "GET /kazan/compliance/policies",
}

func TestPolicyImportPlanCreatesInOrderAndListsReferences(t *testing.T) {
	api, c := newPolicyImportAPI(t, noPoliciesJSON)
	plan, err := LoadPolicyImport(c, "policies", true)
	if err != nil {
		t.Fatal(err)
	}
	if got := api.Calls(); !reflect.DeepEqual(got, lookupCalls) {
		t.Errorf("calls = %v", got)
	}
	if len(plan.Items) != 2 {
		t.Fatalf("items = %+v", plan.Items)
	}
	first, second := plan.Items[0], plan.Items[1]
	if first.KalkanKey != "POL-01" || first.Action != ActionCreate || first.PlannedKey != "KPOL-01" ||
		first.Name != "Information security policy" || first.body != "We protect information." ||
		!reflect.DeepEqual(first.SubPages, []string{"policies/POL-01/annex"}) {
		t.Errorf("first = %+v", first)
	}
	if second.KalkanKey != "POL-02" || second.PlannedKey != "KPOL-02" || second.Name != "Access control policy" ||
		second.KeyNote != "" {
		t.Errorf("second = %+v", second)
	}
	if plan.Writes() != 4 {
		t.Errorf("writes = %d, want 2 creates and 2 deletes", plan.Writes())
	}
	wantRefs := []PolicyReference{
		{Path: "policies", Keys: []PolicyReferenceKey{{KalkanKey: "POL-01", Key: "KPOL-01"}}},
		{Path: "isms/soa", Keys: []PolicyReferenceKey{
			{KalkanKey: "POL-02", Key: "KPOL-02"}, {KalkanKey: "POL-07", Key: ""}, {KalkanKey: "POL-01", Key: "KPOL-01"},
		}},
	}
	if !reflect.DeepEqual(plan.References, wantRefs) {
		t.Errorf("references = %+v", plan.References)
	}
	var out bytes.Buffer
	PrintPolicyImportPlan(&out, plan)
	for _, want := range []string{
		`create    POL-01 → new "Information security policy"`, "  key: KPOL-01",
		"2 policy(s): 2 to create, 0 to update, 0 unchanged.",
		"Moves to the Kalkan trash after every create succeeded:", "  policies/POL-01\n    with policies/POL-01/annex\n",
		"  isms/soa: POL-02 → KPOL-02, POL-07 → no imported policy, POL-01 → KPOL-01",
	} {
		if !strings.Contains(out.String(), want) {
			t.Errorf("plan lacks %q:\n%s", want, out.String())
		}
	}
}

func TestPolicyImportRerunIsUnchanged(t *testing.T) {
	_, c := newPolicyImportAPI(t, `{"data":[`+
		policyRowJSON("k1", "KPOL-01", 1, " information SECURITY policy ")+`,`+
		policyRowJSON("k2", "KPOL-02", 2, "Access control policy")+`]}`)
	plan, err := LoadPolicyImport(c, "policies", false)
	if err != nil {
		t.Fatal(err)
	}
	if plan.Writes() != 0 || plan.Counts().Unchanged != 2 {
		t.Fatalf("plan = %+v", plan)
	}
	if plan.Items[0].Key != "KPOL-01" || plan.Items[0].ID != "k1" || plan.Items[1].Key != "KPOL-02" {
		t.Errorf("items = %+v", plan.Items)
	}
}

func TestPolicyImportRefusesAKeyClash(t *testing.T) {
	_, c := newPolicyImportAPI(t, `{"data":[`+policyRowJSON("k2", "KPOL-02", 2, "Supplier policy")+`]}`)
	_, err := LoadPolicyImport(c, "policies", true)
	if err == nil || !strings.Contains(err.Error(), "1 problem(s); nothing was changed") ||
		!strings.Contains(err.Error(), `policies/POL-02 is KPOL-02, but KPOL-02 exists with the title "Supplier policy"`) {
		t.Errorf("err = %v", err)
	}
}

func TestPolicyImportRefusesAPageWithoutEnglish(t *testing.T) {
	api, c := newPolicyImportAPI(t, noPoliciesJSON)
	api.Respond("GET "+kalkanPagesURL+"/p2", http.StatusOK, kalkanPageJSON("p2", "policies/POL-02",
		[3]string{"TR", "POL-02 Erişim politikası", "Metin"}, [3]string{"EN", "POL-02 Access", "  "}))
	_, err := LoadPolicyImport(c, "policies", false)
	if err == nil || !strings.Contains(err.Error(), "policies/POL-02 has no English title and text") {
		t.Errorf("err = %v", err)
	}
}

func TestPolicyImportRefusesAMissingPoliciesPage(t *testing.T) {
	api := clitest.NewMockAPI(t)
	api.Respond("GET "+kalkanPagesURL, http.StatusOK, `{"data":[]}`)
	_, err := LoadPolicyImport(client.NewWithToken(api.URL(), clitest.OrgIDAcme, "tok"), "isms/policies", false)
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "No Kalkan page at isms/policies") {
		t.Errorf("err = %v, exit %d", err, client.ExitCode(err))
	}
}

func gapPages() []KalkanPolicyPage {
	return []KalkanPolicyPage{
		{ID: "p3", Path: "policies/POL-03", Slug: "POL-03", Title: "POL-03 Backup policy", Body: "B", HasEnglish: true},
		{ID: "p1", Path: "policies/POL-01", Slug: "POL-01", Title: "POL-01 Security policy", Body: "S", HasEnglish: true},
	}
}

func TestValidatePolicyImportNotesAGapInNumbers(t *testing.T) {
	plan, err := ValidatePolicyImport(PolicyImportData{Pages: gapPages(), Prefix: "KPOL"})
	if err != nil {
		t.Fatal(err)
	}
	if plan.Items[0].PlannedKey != "KPOL-01" || plan.Items[0].KeyNote != "" {
		t.Errorf("first = %+v", plan.Items[0])
	}
	if plan.Items[1].PlannedKey != "KPOL-02" ||
		plan.Items[1].KeyNote != "the key will be KPOL-02, not KPOL-03: the API hands out the next number" {
		t.Errorf("second = %+v", plan.Items[1])
	}
}

func TestValidatePolicyImportRerunAfterAGapFindsByTitle(t *testing.T) {
	plan, err := ValidatePolicyImport(PolicyImportData{Pages: gapPages(), Prefix: "KPOL", Policies: []client.CompliancePolicy{
		{ID: "k1", Key: "KPOL-01", Number: 1, Title: "Security policy"},
		{ID: "k2", Key: "KPOL-02", Number: 2, Title: "Backup policy"},
	}})
	if err != nil {
		t.Fatal(err)
	}
	if plan.Writes() != 0 || plan.Items[1].Key != "KPOL-02" ||
		plan.Items[1].KeyNote != "found by its title as KPOL-02, not KPOL-03" {
		t.Errorf("plan = %+v", plan)
	}
}

// A rerun after three pages with a gap imported as KPOL-01..03 finds POL-04 by its title, although
// its own key KPOL-04 is free and the key of POL-03 (KPOL-03) holds the POL-04 policy.
func TestValidatePolicyImportRerunAfterAThreePageGapCreatesNothing(t *testing.T) {
	pages := append(gapPages(), KalkanPolicyPage{ID: "p4", Path: "policies/POL-04", Slug: "POL-04",
		Title: "POL-04 Supplier policy", Body: "U", HasEnglish: true})
	plan, err := ValidatePolicyImport(PolicyImportData{Pages: pages, Prefix: "KPOL", Policies: []client.CompliancePolicy{
		{ID: "k1", Key: "KPOL-01", Number: 1, Title: "Security policy"},
		{ID: "k2", Key: "KPOL-02", Number: 2, Title: "Backup policy"},
		{ID: "k3", Key: "KPOL-03", Number: 3, Title: "Supplier policy"},
	}})
	if err != nil {
		t.Fatal(err)
	}
	if plan.Writes() != 0 || plan.Counts().Unchanged != 3 {
		t.Fatalf("plan = %+v", plan)
	}
	want := []struct{ id, key, note string }{
		{"k1", "KPOL-01", ""},
		{"k2", "KPOL-02", "found by its title as KPOL-02, not KPOL-03"},
		{"k3", "KPOL-03", "found by its title as KPOL-03, not KPOL-04"},
	}
	for i, w := range want {
		it := plan.Items[i]
		if it.ID != w.id || it.Key != w.key || it.PlannedKey != w.key || it.KeyNote != w.note {
			t.Errorf("item %d = %+v, want %+v", i, it, w)
		}
	}
}

// A run that stopped because POL-01 was created as KPOL-02 (a deleted policy had taken KPOL-01)
// resumes: POL-01 is found by its title, and KPOL-02, the key of POL-02, is no clash because POL-01
// claims that policy. Once the rest is created, a further run creates nothing.
func TestValidatePolicyImportRerunAfterAStopOnAnotherKey(t *testing.T) {
	pages := []KalkanPolicyPage{
		{ID: "p1", Path: "policies/POL-01", Slug: "POL-01", Title: "POL-01 Security policy", Body: "S", HasEnglish: true},
		{ID: "p2", Path: "policies/POL-02", Slug: "POL-02", Title: "POL-02 Access policy", Body: "A", HasEnglish: true},
		{ID: "p3", Path: "policies/POL-03", Slug: "POL-03", Title: "POL-03 Backup policy", Body: "B", HasEnglish: true},
	}
	stored := []client.CompliancePolicy{{ID: "k2", Key: "KPOL-02", Number: 2, Title: "Security policy"}}
	plan, err := ValidatePolicyImport(PolicyImportData{Pages: pages, Prefix: "KPOL", Policies: stored})
	if err != nil {
		t.Fatal(err)
	}
	if plan.Counts().Unchanged != 1 || plan.Writes() != 2 {
		t.Fatalf("plan = %+v", plan)
	}
	if it := plan.Items[0]; it.Action != ActionUnchanged || it.ID != "k2" ||
		it.KeyNote != "found by its title as KPOL-02, not KPOL-01" {
		t.Errorf("first = %+v", it)
	}
	if it := plan.Items[1]; it.Action != ActionCreate || it.PlannedKey != "KPOL-03" ||
		it.KeyNote != "the key will be KPOL-03, not KPOL-02: the API hands out the next number" {
		t.Errorf("second = %+v", it)
	}
	if it := plan.Items[2]; it.Action != ActionCreate || it.PlannedKey != "KPOL-04" {
		t.Errorf("third = %+v", it)
	}

	stored = append(stored,
		client.CompliancePolicy{ID: "k3", Key: "KPOL-03", Number: 3, Title: "Access policy"},
		client.CompliancePolicy{ID: "k4", Key: "KPOL-04", Number: 4, Title: "Backup policy"})
	again, err := ValidatePolicyImport(PolicyImportData{Pages: pages, Prefix: "KPOL", Policies: stored})
	if err != nil {
		t.Fatal(err)
	}
	if again.Writes() != 0 || again.Counts().Unchanged != 3 {
		t.Errorf("rerun = %+v", again)
	}
}

func TestValidatePolicyImportCountsPastTheHighestNumber(t *testing.T) {
	plan, err := ValidatePolicyImport(PolicyImportData{Pages: gapPages()[1:], Prefix: "POLICY", Policies: []client.CompliancePolicy{
		{ID: "k4", Key: "POLICY-04", Number: 4, Title: "Hand-made policy"},
	}})
	if err != nil {
		t.Fatal(err)
	}
	if plan.Items[0].PlannedKey != "POLICY-05" || !strings.Contains(plan.Items[0].KeyNote, "not POLICY-01") {
		t.Errorf("item = %+v", plan.Items[0])
	}
}

func TestValidatePolicyImportListsEveryProblem(t *testing.T) {
	pages := []KalkanPolicyPage{
		{ID: "a", Path: "policies/POL-01", Slug: "POL-01", Title: "POL-01 Same", Body: "x", HasEnglish: true},
		{ID: "b", Path: "policies/POL-1", Slug: "POL-1", Title: "POL-1 Other", Body: "x", HasEnglish: true},
		{ID: "c", Path: "policies/POL-02", Slug: "POL-02", Title: "POL-02 same", Body: "x", HasEnglish: true},
		{ID: "d", Path: "policies/POL-03", Slug: "POL-03", Title: "POL-03:", Body: "x", HasEnglish: true},
		{ID: "e", Path: "policies/POL-04", Slug: "POL-04"},
	}
	_, err := ValidatePolicyImport(PolicyImportData{Pages: pages, Prefix: "KPOL"})
	if err == nil {
		t.Fatal("no error")
	}
	for _, want := range []string{
		"4 problem(s)", "policies/POL-1 has the number of policies/POL-01",
		`policies/POL-02 has the title "same" of policies/POL-01`, `policies/POL-03 has no title after its key: "POL-03:"`,
		"policies/POL-04 has no English title and text",
	} {
		if !strings.Contains(err.Error(), want) {
			t.Errorf("err lacks %q: %v", want, err)
		}
	}
}

func TestKalkanPolicyTitlePrefix(t *testing.T) {
	for in, want := range map[string]string{
		"POL-09 Access":        "Access",
		"POL-09: Access":       "Access",
		"POL-09 - Access":      "Access",
		"POL-09 \u2013 Access": "Access",
		"Access":               "Access",
		"Access POL-09":        "Access POL-09",
	} {
		if got := strings.TrimSpace(kalkanPolicyTitlePrefix.ReplaceAllString(in, "")); got != want {
			t.Errorf("%q: got %q, want %q", in, got, want)
		}
	}
}

func TestApplyPolicyImportCreatesThenDeletes(t *testing.T) {
	api, c := newPolicyImportAPI(t, noPoliciesJSON)
	plan, err := LoadPolicyImport(c, "policies", true)
	if err != nil {
		t.Fatal(err)
	}
	number := 0
	api.Handle("POST "+policiesURL, func(w http.ResponseWriter, _ *http.Request) {
		number++
		key := policyKey("KPOL", number)
		clitest.WriteJSON(w, `{"data":`+policyRowJSON("new-"+key, key, number, "x")+`}`)
	})
	api.Respond("DELETE "+kalkanPagesURL+"/p1", http.StatusOK, `{"data":null}`)
	api.Respond("DELETE "+kalkanPagesURL+"/p2", http.StatusOK, `{"data":null}`)
	applied, err := ApplyPolicyImport(c, plan, importOwnerID)
	if err != nil || applied != 4 {
		t.Fatalf("applied %d, err %v", applied, err)
	}
	got := api.Calls()[len(lookupCalls):]
	want := []string{"POST " + policiesURL, "POST " + policiesURL, "DELETE /kalkan/pages/p1", "DELETE /kalkan/pages/p2"}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("calls = %v", got)
	}
	var body map[string]any
	if err := json.Unmarshal([]byte(api.Request("POST "+policiesURL).Body), &body); err != nil {
		t.Fatal(err)
	}
	wantBody := map[string]any{"title": "Information security policy", "ownerId": importOwnerID,
		"body": "We protect information.", "controlIds": []any{}}
	if !reflect.DeepEqual(body, wantBody) {
		t.Errorf("body = %v", body)
	}
	var out bytes.Buffer
	PrintPolicyImportResult(&out, plan)
	if out.String() != "created   POL-01 → KPOL-01\ncreated   POL-02 → KPOL-02\n"+
		"trashed   policies/POL-01\ntrashed   policies/POL-02\n" {
		t.Errorf("result = %q", out.String())
	}
}

func TestApplyPolicyImportDeletesNothingAfterAFailedCreate(t *testing.T) {
	api, c := newPolicyImportAPI(t, noPoliciesJSON)
	plan, err := LoadPolicyImport(c, "policies", true)
	if err != nil {
		t.Fatal(err)
	}
	created := false
	api.Handle("POST "+policiesURL, func(w http.ResponseWriter, _ *http.Request) {
		if created {
			w.WriteHeader(http.StatusUnprocessableEntity)
			_, _ = w.Write([]byte(`{"code":"GEN_VAL_001","message":"Invalid"}`))
			return
		}
		created = true
		clitest.WriteJSON(w, `{"data":`+policyRowJSON("n1", "KPOL-01", 1, "x")+`}`)
	})
	applied, err := ApplyPolicyImport(c, plan, importOwnerID)
	if err == nil || applied != 1 || !strings.Contains(err.Error(), "policy of policies/POL-02") {
		t.Fatalf("applied %d, err %v", applied, err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "DELETE") {
			t.Errorf("deleted after a failed create: %v", api.Calls())
		}
	}
}

func TestApplyPolicyImportStopsOnAnotherKey(t *testing.T) {
	api, c := newPolicyImportAPI(t, noPoliciesJSON)
	plan, err := LoadPolicyImport(c, "policies", true)
	if err != nil {
		t.Fatal(err)
	}
	api.Respond("POST "+policiesURL, http.StatusOK, `{"data":`+policyRowJSON("n5", "KPOL-05", 5, "x")+`}`)
	applied, err := ApplyPolicyImport(c, plan, importOwnerID)
	if err == nil || applied != 1 ||
		!strings.Contains(err.Error(), "policies/POL-01 was created as KPOL-05, not KPOL-01 as planned") {
		t.Fatalf("applied %d, err %v", applied, err)
	}
	if got := api.Calls()[len(lookupCalls):]; !reflect.DeepEqual(got, []string{"POST " + policiesURL}) {
		t.Errorf("calls = %v", got)
	}
}

func TestApplyPolicyImportWithoutDeleteKeepsKalkan(t *testing.T) {
	api, c := newPolicyImportAPI(t, `{"data":[`+policyRowJSON("k1", "KPOL-01", 1, "Information security policy")+`]}`)
	plan, err := LoadPolicyImport(c, "policies", false)
	if err != nil {
		t.Fatal(err)
	}
	if plan.Writes() != 1 {
		t.Fatalf("writes = %d", plan.Writes())
	}
	api.Respond("POST "+policiesURL, http.StatusOK, `{"data":`+policyRowJSON("k2", "KPOL-02", 2, "x")+`}`)
	applied, err := ApplyPolicyImport(c, plan, importOwnerID)
	if err != nil || applied != 1 {
		t.Fatalf("applied %d, err %v", applied, err)
	}
	if got := api.Calls()[len(lookupCalls):]; !reflect.DeepEqual(got, []string{"POST " + policiesURL}) {
		t.Errorf("calls = %v", got)
	}
}
