package compliance

import (
	"errors"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const assetHeader = "key,name,category,owner,location,confidentiality,integrity,availability,criticality,status,retired_reason,description\n"

func TestReadCSVHeaderAliasesBOMQuotesAndBlankLines(t *testing.T) {
	in := "\ufeffKalkan_ID,Name,Category,Owner,Confidentiality,Integrity,Availability,Extra\n" +
		"bm-03,\"AKS, production\",Infrastructure,lead@example.com,High,High,High,x\n" +
		",,,,,,,\n" +
		"BM-04,\"Cloud\nenvironment\",Third-party service,ciso@example.com,High,High,High,\n"
	rows, err := ParseAssetFile(strings.NewReader(in))
	if err != nil {
		t.Fatal(err)
	}
	if len(rows) != 2 {
		t.Fatalf("rows = %+v", rows)
	}
	if rows[0].Line != 2 || rows[0].Key != "BM-03" || rows[0].Input.Name != "AKS, production" ||
		rows[0].Input.Owner != "lead@example.com" {
		t.Errorf("row 0 = %+v", rows[0])
	}
	if rows[1].Line != 4 || rows[1].Input.Name != "Cloud\nenvironment" {
		t.Errorf("row 1 = %+v", rows[1])
	}
}

func TestReadCSVRefusesMissingAndRepeatedColumns(t *testing.T) {
	if _, err := ParseAssetFile(strings.NewReader("key,name\nBM-01,x\n")); err == nil ||
		!strings.Contains(err.Error(), "no column category, confidentiality, integrity, availability") {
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

// assetMembers are the members an asset file's owner e-mails are matched against.
func assetMembers() []client.Member {
	return []client.Member{{UserID: "u1", Email: "ciso@example.com"}, {UserID: "u2", Email: "lead@example.com"}}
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
		"BM1,No dash,Software,ciso@example.com,,High,High,High,,,,\n"+
		"BM-02,Bad enum,Spaceship,ciso@example.com,,Huge,High,High,,,,\n"+
		"BM-03,Retired,Software,ciso@example.com,,High,High,High,,Retired,,\n"+
		"BM-04,Wrong criticality,Software,ciso@example.com,,Low,High,Medium,High,,,\n"+
		"BM-05,Fine,Software,ciso@example.com,,High,High,High,High,,,\n"+
		"BM-05,Again,Software,ciso@example.com,,High,High,High,,,,\n")
	_, err := ValidateAssetImport(rows, nil, assetMembers())
	var ie *ImportError
	if !errors.As(err, &ie) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		`line 2: "BM1" is not a Kalkan asset key, such as BM-03`,
		`line 3: BM-02: invalid category "Spaceship": use one of SOFTWARE, THIRD_PARTY_SERVICE, INFORMATION, INFRASTRUCTURE, HARDWARE, PHYSICAL, ACCOUNT; invalid confidentiality "Huge"`,
		"line 4: BM-03: retirement_reason is required for a RETIRED asset",
		"line 5: BM-04: criticality HIGH is not the median of C/I/A LOW/HIGH/MEDIUM, which is MEDIUM",
		"line 7: BM-05 is already on line 6",
	}
	if len(ie.Problems) != len(want) {
		t.Fatalf("problems = %q", ie.Problems)
	}
	for i, w := range want {
		if !strings.HasPrefix(ie.Problems[i], w) {
			t.Errorf("problem %d = %q, want prefix %q", i, ie.Problems[i], w)
		}
	}
	if !strings.Contains(err.Error(), "nothing was changed") {
		t.Errorf("err = %v", err)
	}
}

func strPtr(s string) *string { return &s }

// A row is the asset whose description notes its Kalkan key; the plan maps each Kalkan key to the
// Kazan key of that asset, or to "new".
func TestValidateAssetImportMapsKalkanKeysThroughTheNote(t *testing.T) {
	loc := "Azure West Europe"
	existing := []client.ComplianceAsset{
		{ID: "a1", Key: "KAST-01", Number: 1, Name: "GitHub organization", Category: "THIRD_PARTY_SERVICE", Owner: client.ComplianceOwner{ID: "u1"},
			Confidentiality: "HIGH", Integrity: "HIGH", Availability: "MEDIUM", Status: "ACTIVE",
			Description: strPtr("Kalkan: BM-01")},
		{ID: "a2", Key: "KAST-02", Number: 2, Name: "Source code", Category: "SOFTWARE", Owner: client.ComplianceOwner{ID: "u1"}, Location: &loc,
			Confidentiality: "HIGH", Integrity: "HIGH", Availability: "MEDIUM", Status: "ACTIVE",
			Description: strPtr("All repositories.\n\nKalkan: BM-02")},
	}
	rows := parseAssets(t, ""+
		"BM-04,Cloud,Third-party service,ciso@example.com,,High,High,High,High,,,The Azure tenant\n"+
		"BM-02,Source code,Software,ciso@example.com,Azure West Europe,High,High,High,,,,All repositories.\n"+
		"BM-01,GitHub organization,Third-party service,ciso@example.com,,High,High,Medium,High,,,\n"+
		"BM-03,AKS,Infrastructure,ciso@example.com,,High,High,High,,,,\n")
	plan, err := ValidateAssetImport(rows, existing, assetMembers())
	if err != nil {
		t.Fatal(err)
	}
	var got []string
	for _, it := range plan.Items {
		got = append(got, it.KalkanKey+" "+it.displayKey()+" "+it.Action+" "+strings.Join(it.Changed, ","))
	}
	want := []string{"BM-01 KAST-01 unchanged ", "BM-02 KAST-02 update availability",
		"BM-03 new create ", "BM-04 new create "}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("plan = %q", got)
	}
	if plan.Writes() != 3 {
		t.Errorf("writes = %d", plan.Writes())
	}
	if d := plan.requests["BM-04"].Description; d == nil || *d != "The Azure tenant\n\nKalkan: BM-04" {
		t.Errorf("BM-04 description = %v", d)
	}
	if d := plan.requests["BM-03"].Description; d == nil || *d != "Kalkan: BM-03" {
		t.Errorf("BM-03 description = %v", d)
	}
}

// Kalkan keys are not kept, so an asset that has the file's key but not the note is not the row.
func TestValidateAssetImportDoesNotMatchByKey(t *testing.T) {
	existing := []client.ComplianceAsset{{ID: "a3", Key: "BM-03", Number: 3, Name: "Made by hand"}}
	rows := parseAssets(t, "BM-03,AKS,Software,ciso@example.com,,High,High,High,,,,\n")
	plan, err := ValidateAssetImport(rows, existing, assetMembers())
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Items) != 1 || plan.Items[0].Action != ActionCreate || plan.Items[0].Key != "" {
		t.Errorf("plan = %+v", plan.Items)
	}
}

// An asset made by hand under the row's name, or a name that two new rows take, is refused; a
// note copied onto two assets is refused for that key.
func TestValidateAssetImportGuardsAgainstDuplicates(t *testing.T) {
	existing := []client.ComplianceAsset{
		{ID: "a7", Key: "KAST-07", Number: 7, Name: "Production AKS cluster"},
		{ID: "a8", Key: "KAST-08", Number: 8, Name: "Vault", Description: strPtr("Kalkan: BM-09")},
		{ID: "a9", Key: "KAST-09", Number: 9, Name: "Vault copy", Description: strPtr("Copied\nKalkan: BM-09")},
	}
	rows := parseAssets(t, ""+
		"BM-02,Fresh,Software,ciso@example.com,,High,High,High,,,,\n"+
		"BM-04,  production aks CLUSTER ,Infrastructure,ciso@example.com,,High,High,High,,,,\n"+
		"BM-05,Backups,Software,ciso@example.com,,High,High,High,,,,\n"+
		"BM-06,BACKUPS,Software,ciso@example.com,,High,High,High,,,,\n"+
		"BM-09,Vault,Software,ciso@example.com,,High,High,High,,,,\n")
	_, err := ValidateAssetImport(rows, existing, assetMembers())
	var ie *ImportError
	if !errors.As(err, &ie) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		`line 3: "production aks CLUSTER" already exists as KAST-07 without the note "Kalkan: BM-04"; add that line to its description to import BM-04 into it, or rename the row`,
		`line 5: "BACKUPS" is already a new row on line 4`,
		`line 6: BM-09 is noted ("Kalkan: BM-09") on KAST-08, KAST-09; keep the note on one of them`,
	}
	if len(ie.Problems) != len(want) {
		t.Fatalf("problems = %q", ie.Problems)
	}
	for i, w := range want {
		if !strings.HasPrefix(ie.Problems[i], w) {
			t.Errorf("problem %d = %q, want prefix %q", i, ie.Problems[i], w)
		}
	}

	fresh := parseAssets(t, "BM-02,Fresh,Software,ciso@example.com,,High,High,High,,,,\n")
	plan, err := ValidateAssetImport(fresh, existing, assetMembers())
	if err != nil || len(plan.Items) != 1 || plan.Items[0].Action != ActionCreate {
		t.Errorf("plan = %+v err %v", plan.Items, err)
	}
}

const riskHeader = "kalkan_id,title,category,owner,likelihood,impact,score,treatment,status,residual_level,approval," +
	"approved_on,approved_by,acceptance_justification,assets,controls,description,treatment_plan\n"

func riskData() RiskImportData {
	return RiskImportData{
		Assets: []client.ComplianceAsset{
			{ID: "a3", Key: "KAST-03", Description: strPtr("Kalkan: BM-03")},
			{ID: "a4", Key: "KAST-04", Description: strPtr("Cloud\n\nKalkan: BM-04")},
			{ID: "a5", Key: "KAST-05"},
		},
		Controls: []client.ComplianceControlListItem{
			{ID: "c1", Key: "KCTL-01"}, {ID: "c2", Key: "KCTL-02"}, {ID: "c3", Key: "KCTL-03"},
		},
		Members: []client.Member{
			{UserID: "u1", Email: "ciso@example.com"}, {UserID: "u2", Email: "ceo@example.com"},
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
		"R-01,No asset,Access,ciso@example.com,4,4,16,REDUCTION,OPEN,,DRAFT,,,,,KCTL-01,,\n"+
		"R-02,Unknown asset,Access,ciso@example.com,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-99,KCTL-01,,\n"+
		"R-03,Bad control,Access,ciso@example.com,4,4,16,REDUCTION,OPEN,,DRAFT,,,,BM-03,KCTL-1;A.8.13,,\n"+
		"R-04,Bad score,Access,ciso@example.com,4,4,15,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-05,Approved without date,Access,ciso@example.com,2,2,4,REDUCTION,OPEN,,APPROVED,,Someone,,BM-03,,,\n"+
		"R-06,Accepted without reason,Access,ciso@example.com,1,2,2,ACCEPTANCE,ACCEPTED,LOW,DRAFT,,,,BM-03,,,\n"+
		"R-07,Out of range,Access,ciso@example.com,6,x,,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-07,Repeated,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"X,Bad id,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	_, err := ValidateRiskImport(rows, riskData())
	var ie *ImportError
	if !errors.As(err, &ie) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		"line 2: R-01: a risk needs at least one asset in the assets column",
		`line 3: R-02: asset BM-99 is not imported: no asset has the note "Kalkan: BM-99" or the key BM-99; import the assets first`,
		"line 4: R-03: control KCTL-1 not found in this organization; control A.8.13 not found in this organization",
		"line 5: R-04: score 15 is not likelihood 4 × impact 4",
		"line 6: R-05: an APPROVED risk needs approved_on and approved_by",
		"line 7: R-06: treatment ACCEPTANCE needs an acceptance_justification",
		"line 8: R-07: impact must be a whole number from 1 to 5",
		"line 9: R-07 is already on line 8",
		`line 10: "X" is not a Kalkan risk key, such as R-07`,
	}
	if len(ie.Problems) != len(want) {
		t.Fatalf("problems = %q", ie.Problems)
	}
	for i, w := range want {
		if !strings.HasPrefix(ie.Problems[i], w) {
			t.Errorf("problem %d = %q, want prefix %q", i, ie.Problems[i], w)
		}
	}
	if !strings.Contains(ie.Problems[6], "likelihood must be between 1 and 5, got 6") {
		t.Errorf("problem 6 = %q", ie.Problems[6])
	}
}

func TestValidateRiskImportPlansAndIsIdempotent(t *testing.T) {
	rows := parseRisks(t, ""+
		"R-02,Backups untested,Operations,ciso@example.com,3,5,15,REDUCTION,IN_TREATMENT,MEDIUM,APPROVED,2026-11-18,"+
		"\"Merthan Tukus (CISO) and Berkhan Tukus (CEO)\",,BM-04,KCTL-03,\"Summary\n\nScenario\",\"| Action |\"\n"+
		"R-01,Single source,Configuration,ciso@example.com,4,4,16,REDUCTION,CONTROLLED,MEDIUM,DRAFT,,,,BM-03;bm-04,KCTL-02;kctl-01,,\n")
	d := riskData()
	plan, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Items) != 2 || plan.Items[0].KalkanKey != "R-01" || plan.Items[1].KalkanKey != "R-02" ||
		plan.Items[0].Key != "" || plan.Items[1].Key != "" ||
		plan.Items[0].Action != ActionCreate || plan.Items[1].Action != ActionCreate {
		t.Fatalf("plan = %+v", plan.Items)
	}
	first := plan.Items[0]
	if !reflect.DeepEqual(first.request.AssetIDs, []string{"a3", "a4"}) ||
		!reflect.DeepEqual(first.controlIDs, []string{"c1", "c2"}) ||
		!reflect.DeepEqual(first.ControlsAdded, []string{"KCTL-01", "KCTL-02"}) ||
		first.request.Description == nil || *first.request.Description != "Kalkan: R-01" {
		t.Errorf("first = %+v", first)
	}
	second := plan.Items[1].request
	if second.ApprovedOn == nil || *second.ApprovedOn != "2026-11-18" || second.Description == nil ||
		*second.Description != "Summary\n\nScenario\n\nKalkan: R-02" {
		t.Errorf("second = %+v", second)
	}

	// The register as the API would answer after the import: a second run changes nothing.
	medium := "MEDIUM"
	d.Risks = []client.ComplianceRisk{
		{ID: "k1", Key: "KRSK-01", Number: 1, Title: "Single source", Category: strPtr("Configuration"), Owner: client.ComplianceOwner{ID: "u1"},
			Description: strPtr("Kalkan: R-01"),
			Likelihood:  4, Impact: 4, Treatment: "REDUCTION", ResidualLevel: &medium, Status: "CONTROLLED", Approval: "DRAFT",
			Assets:   []client.ComplianceAssetSummary{{ID: "a4", Key: "KAST-04"}, {ID: "a3", Key: "KAST-03"}},
			Controls: []client.ComplianceItemControl{{ID: "c1", Key: "KCTL-01"}, {ID: "c2", Key: "KCTL-02"}}},
		{ID: "k2", Key: "KRSK-02", Number: 2, Title: "Backups untested", Category: strPtr("Operations"), Owner: client.ComplianceOwner{ID: "u1"},
			Likelihood: 3, Impact: 5, Treatment: "REDUCTION", ResidualLevel: &medium, Status: "IN_TREATMENT",
			Approval: "APPROVED", ApprovedOn: strPtr("2026-11-18"), ApprovedBy: strPtr("Merthan Tukus (CISO) and Berkhan Tukus (CEO)"),
			Description: strPtr("Summary\n\nScenario\n\nKalkan: R-02"), TreatmentPlan: strPtr("| Action |"),
			Assets:   []client.ComplianceAssetSummary{{ID: "a4", Key: "KAST-04"}},
			Controls: []client.ComplianceItemControl{{ID: "c3", Key: "KCTL-03"}}},
	}
	again, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	if again.Writes() != 0 || again.Items[0].Key != "KRSK-01" || again.Items[1].Key != "KRSK-02" {
		t.Errorf("second run = %+v", again.Items)
	}

	// A changed likelihood and a removed control make an update.
	d.Risks[0].Likelihood = 2
	d.Risks[0].Controls = append(d.Risks[0].Controls, client.ComplianceItemControl{ID: "c3", Key: "KCTL-03"})
	changed, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	it := changed.Items[0]
	if it.Action != ActionUpdate || !reflect.DeepEqual(it.Changed, []string{"likelihood", "controls"}) ||
		!reflect.DeepEqual(it.ControlsRemoved, []string{"KCTL-03"}) || !it.fieldsChanged || !it.setControls {
		t.Errorf("item = %+v", it)
	}
}

// A file that still links risks to requirements is refused, so the change to controls is never
// hidden by a guessed mapping.
func TestParseRiskFileRefusesARequirementsColumn(t *testing.T) {
	for _, column := range []string{"requirements", "requirement_codes", "annex_a"} {
		header := strings.Replace(riskHeader, ",controls,", ","+column+",", 1)
		_, err := ParseRiskFile(strings.NewReader(header +
			"R-01,Single source,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,A.5.9,,\n"))
		if !errors.Is(err, errRequirementsColumn) {
			t.Errorf("%s: err = %v", column, err)
		}
	}
	if !strings.Contains(errRequirementsColumn.Error(), "controls column") {
		t.Errorf("message = %q", errRequirementsColumn)
	}
}

// Without a controls column the import leaves the risks' controls alone.
func TestValidateRiskImportWithoutControlsColumnKeepsControls(t *testing.T) {
	header := strings.Replace(riskHeader, ",controls,", ",", 1)
	rows, err := ParseRiskFile(strings.NewReader(header +
		"R-01,Single source,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,\n"))
	if err != nil {
		t.Fatal(err)
	}
	d := riskData()
	d.Risks = []client.ComplianceRisk{{ID: "k1", Key: "KRSK-01", Number: 1, Title: "Single source",
		Category: strPtr("Access"), Owner: client.ComplianceOwner{ID: "u1"}, Description: strPtr("Kalkan: R-01"), Likelihood: 1, Impact: 1,
		Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT",
		Assets:   []client.ComplianceAssetSummary{{ID: "a3", Key: "KAST-03"}},
		Controls: []client.ComplianceItemControl{{ID: "c1", Key: "KCTL-01"}}}}
	plan, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	if plan.Writes() != 0 || plan.Items[0].setControls {
		t.Errorf("plan = %+v", plan.Items)
	}
}

// A risk is matched by its note, never by a key that happens to equal the Kalkan key, and an asset
// key no note names may be the Kazan key of an asset.
func TestValidateRiskImportMatchesByNoteAndLinksKazanKeys(t *testing.T) {
	rows := parseRisks(t, ""+
		"R-07,Gap,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03;KAST-05,,,\n"+
		"R-09,After a deleted one,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	d := riskData()
	d.Risks = []client.ComplianceRisk{
		{ID: "k3", Key: "KRSK-03", Number: 3, Title: "Old", Owner: client.ComplianceOwner{ID: "u1"}, Description: strPtr("Kalkan: R-07"),
			Likelihood: 1, Impact: 1, Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT",
			Assets: []client.ComplianceAssetSummary{{ID: "a3", Key: "KAST-03"}}},
		{ID: "k9", Key: "R-09", Number: 9, Title: "Made by hand", Owner: client.ComplianceOwner{ID: "u1"},
			Likelihood: 1, Impact: 1, Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT"},
	}
	plan, err := ValidateRiskImport(rows, d)
	if err != nil {
		t.Fatal(err)
	}
	first, second := plan.Items[0], plan.Items[1]
	if first.Key != "KRSK-03" || first.ID != "k3" || first.Action != ActionUpdate ||
		!reflect.DeepEqual(first.Changed, []string{"title", "category", "assets"}) ||
		!reflect.DeepEqual(first.request.AssetIDs, []string{"a3", "a5"}) {
		t.Errorf("first = %+v", first)
	}
	if second.KalkanKey != "R-09" || second.Key != "" || second.Action != ActionCreate {
		t.Errorf("second = %+v", second)
	}
}

func TestValidateRiskImportGuardsAgainstDuplicateTitles(t *testing.T) {
	d := riskData()
	d.Risks = []client.ComplianceRisk{{ID: "k9", Key: "KRSK-09", Number: 9, Title: "Single source", Owner: client.ComplianceOwner{ID: "u1"},
		Likelihood: 1, Impact: 1, Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT",
		Assets: []client.ComplianceAssetSummary{{ID: "a3", Key: "KAST-03"}}}}
	rows := parseRisks(t, ""+
		"R-01,single source ,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-02,Backups untested,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-03,Backups Untested,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	_, err := ValidateRiskImport(rows, d)
	var ie *ImportError
	if !errors.As(err, &ie) || len(ie.Problems) != 2 ||
		ie.Problems[0] != `line 2: "single source" already exists as KRSK-09 without the note "Kalkan: R-01"; add that line to its description to import R-01 into it, or rename the row` ||
		!strings.HasPrefix(ie.Problems[1], `line 4: "Backups Untested" is already a new row on line 3`) {
		t.Fatalf("err = %v", err)
	}

	fresh := parseRisks(t, "R-02,Backups untested,Access,ciso@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	plan, err := ValidateRiskImport(fresh, d)
	if err != nil || len(plan.Items) != 1 || plan.Items[0].Action != ActionCreate {
		t.Errorf("plan = %+v err %v", plan.Items, err)
	}
}

func TestWithKalkanNote(t *testing.T) {
	for _, tc := range []struct{ in, want string }{
		{"", "Kalkan: BM-07"},
		{"  ", "Kalkan: BM-07"},
		{"Cluster\n", "Cluster\n\nKalkan: BM-07"},
	} {
		got := withKalkanNote(tc.in, "BM-07")
		if got != tc.want {
			t.Errorf("withKalkanNote(%q) = %q", tc.in, got)
		}
		if keys := kalkanKeys(&got); !reflect.DeepEqual(keys, []string{"BM-07"}) {
			t.Errorf("kalkanKeys(%q) = %q", got, keys)
		}
	}
	// Only a line of its own counts as the note.
	if keys := kalkanKeys(strPtr("See Kalkan: BM-07 for details")); keys != nil {
		t.Errorf("keys = %q", keys)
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
	in := RiskInput{Title: "T", Owner: "ciso@example.com", Likelihood: 2, Impact: 3, Treatment: "reduction", Status: "open",
		ApprovedOn: "2026-11-18", Assets: []string{"BM-03"}}
	if _, err := in.Request(); err == nil || !strings.Contains(err.Error(), "a DRAFT risk takes no approved_on") {
		t.Errorf("err = %v", err)
	}
	in.Approval, in.ApprovedBy = "approved", "CISO"
	req, err := in.Request()
	if err != nil || req.Approval != "APPROVED" || req.Treatment != "REDUCTION" || req.Status != "OPEN" {
		t.Errorf("req = %+v err %v", req, err)
	}
}

// An IN_REVIEW risk keeps its last approval visible, so it takes the date and the approvers
// together or neither.
func TestRiskInputInReviewTakesBothApprovalFieldsOrNeither(t *testing.T) {
	in := RiskInput{Title: "T", Owner: "ciso@example.com", Likelihood: 2, Impact: 3, Treatment: "reduction", Status: "open",
		Approval: "in review", ApprovedOn: "2026-11-18", Assets: []string{"BM-03"}}
	if _, err := in.Request(); err == nil || !strings.Contains(err.Error(), "an IN_REVIEW risk takes approved_on and approved_by together or neither") {
		t.Errorf("err = %v", err)
	}
	in.ApprovedBy = "CISO"
	if req, err := in.Request(); err != nil || req.Approval != "IN_REVIEW" {
		t.Errorf("req = %+v err %v", req, err)
	}
	in.ApprovedOn, in.ApprovedBy = "", ""
	if _, err := in.Request(); err != nil {
		t.Errorf("err = %v", err)
	}
}

// The owner column names a user by e-mail, case ignored, or by user id; a value no member has
// refuses its row, and a changed owner makes an update.
func TestValidateRiskImportResolvesOwners(t *testing.T) {
	const ownerID = "0b6f5c2e-3a1d-4f7e-9c8b-2d4e6f8a0b1c"
	rows := parseRisks(t, ""+
		"R-01,Single source,Access,CEO@Example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-02,Backups untested,Access,"+ownerID+",1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-03,Nobody,Access,nobody@example.com,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"+
		"R-04,No owner,Access,,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n")
	_, err := ValidateRiskImport(rows, riskData())
	var ie *ImportError
	if !errors.As(err, &ie) || len(ie.Problems) != 2 ||
		!strings.HasPrefix(ie.Problems[0], `line 4: R-03: owner: no member of the organization matches "nobody@example.com"`) ||
		!strings.HasPrefix(ie.Problems[1], "line 5: R-04: owner is required") {
		t.Fatalf("err = %v", err)
	}

	plan, err := ValidateRiskImport(rows[:2], riskData())
	if err != nil {
		t.Fatal(err)
	}
	if plan.Items[0].request.OwnerID != "u2" || plan.Items[1].request.OwnerID != ownerID {
		t.Errorf("owners = %q, %q", plan.Items[0].request.OwnerID, plan.Items[1].request.OwnerID)
	}

	d := riskData()
	d.Risks = []client.ComplianceRisk{{ID: "k1", Key: "KRSK-01", Number: 1, Title: "Single source",
		Category: strPtr("Access"), Owner: client.ComplianceOwner{ID: "u1"}, Description: strPtr("Kalkan: R-01"),
		Likelihood: 1, Impact: 1, Treatment: "REDUCTION", Status: "OPEN", Approval: "DRAFT",
		Assets: []client.ComplianceAssetSummary{{ID: "a3", Key: "KAST-03"}}}}
	changed, err := ValidateRiskImport(rows[:1], d)
	if err != nil {
		t.Fatal(err)
	}
	if it := changed.Items[0]; it.Action != ActionUpdate || !reflect.DeepEqual(it.Changed, []string{"owner"}) {
		t.Errorf("item = %+v", it)
	}
}

// A file that names owners by role is refused rather than guessing a person from the role, and a
// file without an owner column is refused before any row is checked.
func TestParseRiskFileRefusesOwnerRoleAndMissingOwner(t *testing.T) {
	row := "R-01,Single source,Access,CISO,1,1,1,REDUCTION,OPEN,,DRAFT,,,,BM-03,,,\n"
	header := strings.Replace(riskHeader, ",owner,", ",owner_role,", 1)
	if _, err := ParseRiskFile(strings.NewReader(header + row)); !errors.Is(err, errOwnerRoleColumn) {
		t.Errorf("owner_role: err = %v", err)
	}
	header = strings.Replace(riskHeader, ",owner,", ",remark,", 1)
	if _, err := ParseRiskFile(strings.NewReader(header + row)); !errors.Is(err, errNoOwnerColumn) {
		t.Errorf("no owner: err = %v", err)
	}
	header = strings.Replace(riskHeader, ",owner,", ",owner_email,", 1)
	rows, err := ParseRiskFile(strings.NewReader(header + strings.Replace(row, ",CISO,", ",ciso@example.com,", 1)))
	if err != nil || rows[0].Input.Owner != "ciso@example.com" {
		t.Errorf("owner_email: rows = %+v err %v", rows, err)
	}
}

// An asset's owner column names a user by e-mail, case ignored, or by user id; a value no member
// has refuses its row, and a changed owner makes an update.
func TestValidateAssetImportResolvesOwners(t *testing.T) {
	const ownerID = "0b6f5c2e-3a1d-4f7e-9c8b-2d4e6f8a0b1c"
	rows := parseAssets(t, ""+
		"BM-01,GitHub organization,Software,LEAD@Example.com,,High,High,High,,,,\n"+
		"BM-02,Source code,Software,"+ownerID+",,High,High,High,,,,\n"+
		"BM-03,Nobody,Software,nobody@example.com,,High,High,High,,,,\n"+
		"BM-04,No owner,Software,,,High,High,High,,,,\n")
	_, err := ValidateAssetImport(rows, nil, assetMembers())
	var ie *ImportError
	if !errors.As(err, &ie) || len(ie.Problems) != 2 ||
		!strings.HasPrefix(ie.Problems[0], `line 4: BM-03: owner: no member of the organization matches "nobody@example.com"`) ||
		!strings.HasPrefix(ie.Problems[1], "line 5: BM-04: owner is required") {
		t.Fatalf("err = %v", err)
	}

	plan, err := ValidateAssetImport(rows[:2], nil, assetMembers())
	if err != nil {
		t.Fatal(err)
	}
	if plan.requests["BM-01"].OwnerID != "u2" || plan.requests["BM-02"].OwnerID != ownerID {
		t.Errorf("owners = %q, %q", plan.requests["BM-01"].OwnerID, plan.requests["BM-02"].OwnerID)
	}

	existing := []client.ComplianceAsset{{ID: "a1", Key: "KAST-01", Number: 1, Name: "GitHub organization",
		Category: "SOFTWARE", Owner: client.ComplianceOwner{ID: "u1"}, Confidentiality: "HIGH", Integrity: "HIGH",
		Availability: "HIGH", Status: "ACTIVE", Description: strPtr("Kalkan: BM-01")}}
	changed, err := ValidateAssetImport(rows[:1], existing, assetMembers())
	if err != nil {
		t.Fatal(err)
	}
	if it := changed.Items[0]; it.Action != ActionUpdate || !reflect.DeepEqual(it.Changed, []string{"owner"}) {
		t.Errorf("item = %+v", it)
	}
}

// An asset file that names owners by role is refused rather than guessing a person from the role,
// and a file without an owner column is refused before any row is checked.
func TestParseAssetFileRefusesOwnerRoleAndMissingOwner(t *testing.T) {
	row := "BM-01,GitHub organization,Software,CISO,,High,High,High,,,,\n"
	header := strings.Replace(assetHeader, ",owner,", ",owner_role,", 1)
	if _, err := ParseAssetFile(strings.NewReader(header + row)); !errors.Is(err, errAssetOwnerRoleColumn) {
		t.Errorf("owner_role: err = %v", err)
	}
	header = strings.Replace(assetHeader, ",owner,", ",remark,", 1)
	if _, err := ParseAssetFile(strings.NewReader(header + row)); !errors.Is(err, errAssetNoOwnerColumn) {
		t.Errorf("no owner: err = %v", err)
	}
	header = strings.Replace(assetHeader, ",owner,", ",owner_id,", 1)
	rows, err := ParseAssetFile(strings.NewReader(header + strings.Replace(row, ",CISO,", ",u1,", 1)))
	if err != nil || rows[0].Input.Owner != "u1" {
		t.Errorf("owner_id: rows = %+v err %v", rows, err)
	}
}
