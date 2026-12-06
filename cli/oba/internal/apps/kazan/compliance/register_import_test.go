package compliance

import (
	"errors"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const assetHeader = "key,name,category,owner_role,location,confidentiality,integrity,availability,criticality,status,retired_reason,description\n"

func TestReadCSVHeaderAliasesBOMQuotesAndBlankLines(t *testing.T) {
	in := "\ufeffKalkan_ID,Name,Category,Owner,Confidentiality,Integrity,Availability,Extra\n" +
		"bm-03,\"AKS, production\",Infrastructure,Kalseer Lead Engineer,High,High,High,x\n" +
		",,,,,,,\n" +
		"BM-04,\"Cloud\nenvironment\",Third-party service,CISO,High,High,High,\n"
	rows, err := ParseAssetFile(strings.NewReader(in))
	if err != nil {
		t.Fatal(err)
	}
	if len(rows) != 2 {
		t.Fatalf("rows = %+v", rows)
	}
	if rows[0].Line != 2 || rows[0].Key != "BM-03" || rows[0].Input.Name != "AKS, production" ||
		rows[0].Input.OwnerRole != "Kalseer Lead Engineer" {
		t.Errorf("row 0 = %+v", rows[0])
	}
	if rows[1].Line != 4 || rows[1].Input.Name != "Cloud\nenvironment" {
		t.Errorf("row 1 = %+v", rows[1])
	}
}

func TestReadCSVRefusesMissingAndRepeatedColumns(t *testing.T) {
	if _, err := ParseAssetFile(strings.NewReader("key,name\nBM-01,x\n")); err == nil ||
		!strings.Contains(err.Error(), "no column category, owner_role, confidentiality, integrity, availability") {
		t.Errorf("err = %v", err)
	}
	if _, err := ParseAssetFile(strings.NewReader("key,kalkan_id\n")); err == nil || !strings.Contains(err.Error(), "column key twice") {
		t.Errorf("err = %v", err)
	}
	if _, err := ParseAssetFile(strings.NewReader("")); err == nil || !strings.Contains(err.Error(), "empty") {
		t.Errorf("err = %v", err)
	}
}

func TestCriticalityIsTheMedian(t *testing.T) {
	for _, tc := range []struct{ c, i, a, want string }{
		{"LOW", "HIGH", "HIGH", "HIGH"},
		{"MEDIUM", "HIGH", "MEDIUM", "MEDIUM"},
		{"HIGH", "LOW", "MEDIUM", "MEDIUM"},
		{"LOW", "LOW", "HIGH", "LOW"},
	} {
		if got := Criticality(tc.c, tc.i, tc.a); got != tc.want {
			t.Errorf("Criticality(%s,%s,%s) = %s, want %s", tc.c, tc.i, tc.a, got, tc.want)
		}
	}
}

func parseAssets(t *testing.T, body string) []AssetRow {
	t.Helper()
	rows, err := ParseAssetFile(strings.NewReader(assetHeader + body))
	if err != nil {
		t.Fatal(err)
	}
	return rows
}

func TestValidateAssetImportListsEveryBadRow(t *testing.T) {
	rows := parseAssets(t, ""+
		"BM-1,Short key,Software,CISO,,High,High,High,,,,\n"+
		"BM-02,Bad enum,Spaceship,CISO,,Huge,High,High,,,,\n"+
		"BM-03,Retired,Software,CISO,,High,High,High,,Retired,,\n"+
		"BM-04,Wrong criticality,Software,CISO,,Low,High,Medium,High,,,\n"+
		"BM-05,Fine,Software,CISO,,High,High,High,High,,,\n"+
		"BM-05,Again,Software,CISO,,High,High,High,,,,\n")
	_, err := ValidateAssetImport(rows, nil)
	var ie *ImportError
	if !errors.As(err, &ie) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		`line 2: "BM-1" is not an asset key`,
		`line 3: BM-02: invalid category "Spaceship"`,
		`line 3: BM-02: invalid category "Spaceship": use one of SOFTWARE, THIRD_PARTY_SERVICE, INFORMATION, INFRASTRUCTURE, HARDWARE, PHYSICAL, ACCOUNT; invalid confidentiality "Huge"`,
		"line 4: BM-03: --retirement-reason is required for a RETIRED asset",
		"line 5: BM-04: criticality HIGH is not the median of C/I/A LOW/HIGH/MEDIUM, which is MEDIUM",
		"line 7: BM-05 is already on line 6",
	}
	if len(ie.Problems) != 5 {
		t.Fatalf("problems = %q", ie.Problems)
	}
	for _, w := range want {
		found := false
		for _, p := range ie.Problems {
			if strings.HasPrefix(p, w) {
				found = true
			}
		}
		if !found {
			t.Errorf("no problem starting %q in %q", w, ie.Problems)
		}
	}
	if !strings.Contains(err.Error(), "nothing was changed") {
		t.Errorf("err = %v", err)
	}
}

func TestValidateAssetImportPlansCreateUpdateUnchanged(t *testing.T) {
	loc := "Azure West Europe"
	existing := []client.ComplianceAsset{
		{ID: "a1", Key: "BM-01", Number: 1, Name: "GitHub organization", Category: "THIRD_PARTY_SERVICE", OwnerRole: "CISO",
			Confidentiality: "HIGH", Integrity: "HIGH", Availability: "MEDIUM", Status: "ACTIVE"},
		{ID: "a2", Key: "BM-02", Number: 2, Name: "Source code", Category: "SOFTWARE", OwnerRole: "CISO", Location: &loc,
			Confidentiality: "HIGH", Integrity: "HIGH", Availability: "MEDIUM", Status: "ACTIVE"},
	}
	rows := parseAssets(t, ""+
		"BM-04,Cloud,Third-party service,CISO,,High,High,High,High,,,\n"+
		"BM-02,Source code,Software,CISO,Azure West Europe,High,High,High,,,,\n"+
		"BM-01,GitHub organization,Third-party service,CISO,,High,High,Medium,High,,,\n"+
		"BM-03,AKS,Infrastructure,CISO,,High,High,High,,,,\n")
	plan, err := ValidateAssetImport(rows, existing)
	if err != nil {
		t.Fatal(err)
	}
	var got []string
	for _, it := range plan.Items {
		got = append(got, it.SourceID+" "+it.displayKey()+" "+it.Action+" "+strings.Join(it.Changed, ","))
	}
	want := []string{"BM-01 BM-01 unchanged ", "BM-02 BM-02 update availability",
		"BM-03 " + NewKeyLabel + " create ", "BM-04 " + NewKeyLabel + " create "}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("plan = %q", got)
	}
	if plan.Writes() != 3 {
		t.Errorf("writes = %d", plan.Writes())
	}
}

// The API hands out new keys from a counter that never reuses a number, so the plan guesses no key:
// a gap or another prefix in the file is a create whose key comes from the create's answer.
func TestValidateAssetImportPredictsNoNewKey(t *testing.T) {
	existing := []client.ComplianceAsset{{ID: "a1", Key: "BM-01", Number: 1}}
	rows := parseAssets(t, ""+
		"BM-03,Gap,Software,CISO,,High,High,High,,,,\n"+
		"XY-02,Prefix,Software,CISO,,High,High,High,,,,\n")
	plan, err := ValidateAssetImport(rows, existing)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Items) != 2 {
		t.Fatalf("plan = %+v", plan.Items)
	}
	for _, it := range plan.Items {
		if it.Action != ActionCreate || it.Key != "" || it.displayKey() != NewKeyLabel {
			t.Errorf("item = %+v", it)
		}
	}
	if plan.Items[0].SourceID != "XY-02" || plan.Items[1].SourceID != "BM-03" {
		t.Errorf("order = %+v", plan.Items)
	}
}

// A re-run of a file whose new row was created under another key is refused, as is a name that two
// new rows of the file take; a name nobody has yet is still created.
func TestValidateAssetImportGuardsAgainstDuplicateNames(t *testing.T) {
	existing := []client.ComplianceAsset{{ID: "a7", Key: "BM-07", Number: 7, Name: "Production AKS cluster"}}
	rows := parseAssets(t, ""+
		"BM-02,Fresh,Software,CISO,,High,High,High,,,,\n"+
		"BM-04,  production aks CLUSTER ,Infrastructure,CISO,,High,High,High,,,,\n"+
		"BM-05,Backups,Software,CISO,,High,High,High,,,,\n"+
		"BM-06,BACKUPS,Software,CISO,,High,High,High,,,,\n")
	_, err := ValidateAssetImport(rows, existing)
	var ie *ImportError
	if !errors.As(err, &ie) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		`line 3: "production aks CLUSTER" already exists as BM-07; put BM-07 in the file instead of BM-04`,
		`line 5: "BACKUPS" is already a new row on line 4`,
	}
	if len(ie.Problems) != len(want) {
		t.Fatalf("problems = %q", ie.Problems)
	}
	for i, w := range want {
		if !strings.HasPrefix(ie.Problems[i], w) {
			t.Errorf("problem %d = %q, want prefix %q", i, ie.Problems[i], w)
		}
	}

	fresh := parseAssets(t, "BM-02,Fresh,Software,CISO,,High,High,High,,,,\n")
	plan, err := ValidateAssetImport(fresh, existing)
	if err != nil || len(plan.Items) != 1 || plan.Items[0].Action != ActionCreate {
		t.Errorf("plan = %+v err %v", plan.Items, err)
	}
}

const riskHeader = "kalkan_id,title,category,owner_role,likelihood,impact,score,treatment,status,residual_level,approval," +
	"approved_on,approved_by,acceptance_justification,assets,requirements,description,treatment_plan\n"

func riskData() RiskImportData {
	return RiskImportData{
		FrameworkKey: "ISO27001:2022",
		Assets: []client.ComplianceAsset{
			{ID: "a3", Key: "BM-03"}, {ID: "a4", Key: "BM-04"},
		},
		Requirements: []client.ComplianceRequirement{
			{ID: "r59", Code: "A.5.9"}, {ID: "r89", Code: "A.8.9"}, {ID: "r813", Code: "A.8.13"},
		},
	}
}

func parseRisks(t *testing.T, body string) []RiskRow {
	t.Helper()
	rows, err := ParseRiskFile(strings.NewReader(riskHeader + body))
	if err != nil {
		t.Fatal(err)
	}
	return rows
}

func TestValidateRiskImportListsEveryBadRow(t *testing.T) {
	rows := parseRisks(t, ""+
		"R-01,No asset,Access,CISO,4,4,16,REDUCTION,OPEN,,DRAFT,,,,,A.5.9,,\n"+
		"R-02,Unknown asset,Access,CISO,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-99,A.5.9,,\n"+
		"R-03,Bad code,Access,CISO,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-03,A.8.1;6.1.3,,\n"+
		"R-04,Bad score,Access,CISO,4,4,15,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-05,Approved without date,Access,CISO,2,2,4,REDUCTION,OPEN,,APPROVED,,Someone,,BM-03,,,\n"+
		"R-06,Accepted without reason,Access,CISO,1,2,2,ACCEPTANCE,ACCEPTED,LOW,DRAFT,,,,BM-03,,,\n"+
		"R-07,Out of range,Access,CISO,6,x,,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-07,Repeated,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"X,Bad id,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	_, err := ValidateRiskImport(rows, riskData())
	var ie *ImportError
	if !errors.As(err, &ie) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		"line 2: R-01: a risk needs at least one asset",
		"line 3: R-02: asset BM-99 not found in this organization",
		`line 4: R-03: "A.8.1" is not a requirement of ISO27001:2022; "6.1.3" is not a requirement of ISO27001:2022`,
		"line 5: R-04: score 15 is not likelihood 4 × impact 4",
		"line 6: R-05: an APPROVED risk needs --approved-on and --approved-by",
		"line 7: R-06: treatment ACCEPTANCE needs --acceptance-justification",
		"line 8: R-07: impact must be a whole number from 1 to 5",
		"line 9: R-07 is already on line 8",
		`line 10: "X" is not a risk id`,
	}
	if len(ie.Problems) != len(want) {
		t.Fatalf("problems = %q", ie.Problems)
	}
	for i, w := range want {
		if !strings.HasPrefix(ie.Problems[i], w) {
			t.Errorf("problem %d = %q, want prefix %q", i, ie.Problems[i], w)
		}
	}
	if !strings.Contains(ie.Problems[6], "--likelihood must be between 1 and 5, got 6") {
		t.Errorf("problem 6 = %q", ie.Problems[6])
	}
}

func TestValidateRiskImportPlansAndIsIdempotent(t *testing.T) {
	rows := parseRisks(t, ""+
		"R-02,Backups untested,Operations,CISO,3,5,15,REDUCTION,IN_TREATMENT,MEDIUM,APPROVED,2026-11-18,"+
		"\"Merthan Tukus (CISO) and Berkhan Tukus (CEO)\",,BM-04,A.8.13,\"Summary\n\nScenario\",\"| Action |\"\n"+
		"R-01,Single source,Configuration,CISO,4,4,16,REDUCTION,CONTROLLED,MEDIUM,DRAFT,,,,BM-03;BM-04,A.5.9;a.8.9,,\n")
	d := riskData()
	plan, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Items) != 2 || plan.Items[0].SourceID != "R-01" || plan.Items[1].SourceID != "R-02" ||
		plan.Items[0].Key != "" || plan.Items[1].Key != "" ||
		plan.Items[0].Action != ActionCreate || plan.Items[1].Action != ActionCreate {
		t.Fatalf("plan = %+v", plan.Items)
	}
	first := plan.Items[0]
	if !reflect.DeepEqual(first.request.AssetIDs, []string{"a3", "a4"}) ||
		!reflect.DeepEqual(first.requirementIDs, []string{"r59", "r89"}) ||
		!reflect.DeepEqual(first.RequirementsAdded, []string{"A.5.9", "A.8.9"}) {
		t.Errorf("first = %+v", first)
	}
	second := plan.Items[1].request
	if second.ApprovedOn == nil || *second.ApprovedOn != "2026-11-18" || second.Description == nil ||
		*second.Description != "Summary\n\nScenario" {
		t.Errorf("second = %+v", second)
	}

	// The register as the API would answer after the import: a second run changes nothing.
	str := func(s string) *string { return &s }
	medium := "MEDIUM"
	d.Risks = []client.ComplianceRisk{
		{ID: "k1", Key: "RSK-01", Number: 1, Title: "Single source", Category: str("Configuration"), OwnerRole: "CISO",
			Likelihood: 4, Impact: 4, Treatment: "REDUCTION", ResidualLevel: &medium, Status: "CONTROLLED", Approval: "DRAFT",
			Assets:       []client.ComplianceRiskAsset{{ID: "a4", Key: "BM-04"}, {ID: "a3", Key: "BM-03"}},
			Requirements: []client.ComplianceRiskRequirement{{ID: "r59", Code: "A.5.9"}, {ID: "r89", Code: "A.8.9"}}},
		{ID: "k2", Key: "RSK-02", Number: 2, Title: "Backups untested", Category: str("Operations"), OwnerRole: "CISO",
			Likelihood: 3, Impact: 5, Treatment: "REDUCTION", ResidualLevel: &medium, Status: "IN_TREATMENT",
			Approval: "APPROVED", ApprovedOn: str("2026-11-18"), ApprovedBy: str("Merthan Tukus (CISO) and Berkhan Tukus (CEO)"),
			Description: str("Summary\n\nScenario"), TreatmentPlan: str("| Action |"),
			Assets:       []client.ComplianceRiskAsset{{ID: "a4", Key: "BM-04"}},
			Requirements: []client.ComplianceRiskRequirement{{ID: "r813", Code: "A.8.13"}}},
	}
	again, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	if again.Writes() != 0 {
		t.Errorf("second run = %+v", again.Items)
	}

	// A changed likelihood and a removed requirement make an update.
	d.Risks[0].Likelihood = 2
	d.Risks[0].Requirements = append(d.Risks[0].Requirements, client.ComplianceRiskRequirement{ID: "r813", Code: "A.8.13"})
	changed, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	it := changed.Items[0]
	if it.Action != ActionUpdate || !reflect.DeepEqual(it.Changed, []string{"likelihood", "requirements"}) ||
		!reflect.DeepEqual(it.RequirementsRemoved, []string{"A.8.13"}) || !it.fieldsChanged || !it.setRequirements {
		t.Errorf("item = %+v", it)
	}
}

func TestValidateRiskImportMatchesThePrefixAndPredictsNoNewKey(t *testing.T) {
	rows := parseRisks(t, ""+
		"R-07,Gap,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-09,After a deleted one,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	d := riskData()
	d.Prefix = "RISK"
	d.Risks = []client.ComplianceRisk{{ID: "k7", Key: "RISK-07", Number: 7, Title: "Old", OwnerRole: "CISO",
		Likelihood: 1, Impact: 1, Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT",
		Assets: []client.ComplianceRiskAsset{{ID: "a3", Key: "BM-03"}}}}
	plan, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	first, second := plan.Items[0], plan.Items[1]
	if first.Key != "RISK-07" || first.ID != "k7" || first.Action != ActionUpdate ||
		!reflect.DeepEqual(first.Changed, []string{"title", "category"}) {
		t.Errorf("first = %+v", first)
	}
	if second.SourceID != "R-09" || second.Key != "" || second.Action != ActionCreate {
		t.Errorf("second = %+v", second)
	}
}

func TestValidateRiskImportGuardsAgainstDuplicateTitles(t *testing.T) {
	d := riskData()
	d.Risks = []client.ComplianceRisk{{ID: "k9", Key: "RSK-09", Number: 9, Title: "Single source", OwnerRole: "CISO",
		Likelihood: 1, Impact: 1, Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT",
		Assets: []client.ComplianceRiskAsset{{ID: "a3", Key: "BM-03"}}}}
	rows := parseRisks(t, ""+
		"R-01,single source ,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-02,Backups untested,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-03,Backups Untested,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	_, err := ValidateRiskImport(rows, d)
	var ie *ImportError
	if !errors.As(err, &ie) || len(ie.Problems) != 2 ||
		ie.Problems[0] != `line 2: "single source" already exists as RSK-09; put RSK-09 in the file instead of R-01` ||
		!strings.HasPrefix(ie.Problems[1], `line 4: "Backups Untested" is already a new row on line 3`) {
		t.Fatalf("err = %v", err)
	}

	fresh := parseRisks(t, "R-02,Backups untested,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	plan, err := ValidateRiskImport(fresh, d)
	if err != nil || len(plan.Items) != 1 || plan.Items[0].Action != ActionCreate {
		t.Errorf("plan = %+v err %v", plan.Items, err)
	}
}

func TestParseSort(t *testing.T) {
	for _, tc := range []struct {
		by, dir, wantBy, wantDir string
		wantError                bool
	}{
		{"", "", "", "", false},
		{"score", "desc", "score", "DESC", false},
		{" updatedAt ", "ASC", "updatedAt", "ASC", false},
		{"key", "down", "", "", true},
		{"name", "", "", "", true},
	} {
		by, dir, err := ParseSort(tc.by, tc.dir, RiskSortFields)
		if (err != nil) != tc.wantError || by != tc.wantBy || dir != tc.wantDir {
			t.Errorf("ParseSort(%q, %q) = %q %q %v", tc.by, tc.dir, by, dir, err)
		}
	}
}

func TestRiskInputApprovalAndAssets(t *testing.T) {
	in := RiskInput{Title: "T", OwnerRole: "CISO", Likelihood: 2, Impact: 3, Treatment: "reduction", Status: "open",
		ApprovedOn: "2026-11-18", Assets: []string{"BM-03"}}
	if _, err := in.Request(); err == nil || !strings.Contains(err.Error(), "a DRAFT risk takes no --approved-on") {
		t.Errorf("err = %v", err)
	}
	in.Approval, in.ApprovedBy = "approved", "CISO"
	req, err := in.Request()
	if err != nil || req.Approval != "APPROVED" || req.Treatment != "REDUCTION" || req.Status != "OPEN" {
		t.Errorf("req = %+v err %v", req, err)
	}
	u := RiskUpdate{Approval: ptr("draft")}
	merged := u.Merge(in)
	if merged.ApprovedOn != "" || merged.ApprovedBy != "" {
		t.Errorf("merged = %+v", merged)
	}
}

func TestEvidenceInputSource(t *testing.T) {
	id := "0b9d4c1e-0000-4000-8000-000000000207"
	req, err := EvidenceInput{Title: "Logs", Type: "pull-request", Source: id, CollectedAt: "2026-12-05"}.Request()
	if err != nil || req.PullRequestID == nil || *req.PullRequestID != id || req.TicketID != nil {
		t.Errorf("req = %+v err %v", req, err)
	}
	if _, err := (EvidenceInput{Title: "Logs", Type: "ticket"}).Request(); err == nil ||
		!strings.Contains(err.Error(), "type TICKET needs --source") {
		t.Errorf("err = %v", err)
	}
	if _, err := (EvidenceInput{Title: "Report", Type: "file", Source: id}).Request(); err == nil ||
		!strings.Contains(err.Error(), "a FILE item takes no --source") {
		t.Errorf("err = %v", err)
	}
	for _, day := range []string{"31.03.2027", "2026-13-45"} {
		if _, err := (EvidenceInput{Title: "Logs", Type: "ticket", Source: id, ValidUntil: day}).Request(); err == nil ||
			!strings.Contains(err.Error(), "--valid-until: invalid date") {
			t.Errorf("%s: err = %v", day, err)
		}
	}
}

func ptr(s string) *string { return &s }
