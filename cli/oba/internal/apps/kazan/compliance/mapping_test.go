package compliance

import (
	"errors"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestParseMapping(t *testing.T) {
	rows, err := ParseMapping(strings.NewReader("\ufeffcontrol_key, iso_id ,confidence\nKCTL-01,A.8.5,high\n\n kctl-02 , a.5.16 ,\nKCTL-03,A.8.2\n"))
	if err != nil {
		t.Fatal(err)
	}
	want := []MappingRow{
		{Line: 2, ControlKey: "KCTL-01", ISOID: "A.8.5", Confidence: "high"},
		{Line: 4, ControlKey: "kctl-02", ISOID: "a.5.16"},
		{Line: 5, ControlKey: "KCTL-03", ISOID: "A.8.2"},
	}
	if !reflect.DeepEqual(rows, want) {
		t.Errorf("rows = %+v", rows)
	}
}

func TestParseMappingColumnsInAnyOrderWithoutConfidence(t *testing.T) {
	rows, err := ParseMapping(strings.NewReader("iso_id,control_key\nA.8.13,KCTL-51\n"))
	if err != nil || len(rows) != 1 || rows[0].ControlKey != "KCTL-51" || rows[0].ISOID != "A.8.13" {
		t.Fatalf("rows %+v err %v", rows, err)
	}
}

func TestParseMappingRefusesBadLayout(t *testing.T) {
	for name, tc := range map[string]struct{ in, want string }{
		"empty":          {"", "the mapping file is empty"},
		"no iso_id":      {"control_key,requirement\nKCTL-01,A.8.5\n", "the header has no column iso_id"},
		"no control_key": {"control,iso_id\nKCTL-01,A.8.5\n", "the header has no column control_key"},
		"twice":          {"control_key,iso_id,iso_id\n", "the header names column iso_id twice"},
		"bad quote":      {"control_key,iso_id\n\"KCTL-01,A.8.5\n", "failed to read the mapping file"},
	} {
		t.Run(name, func(t *testing.T) {
			_, err := ParseMapping(strings.NewReader(tc.in))
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Errorf("err = %v, want %q", err, tc.want)
			}
		})
	}
}

const iso = "ISO27001:2022"

var (
	testControls = []client.ComplianceControl{
		{ID: "c1", Key: "KCTL-01", Name: "MFA"},
		{ID: "c2", Key: "KCTL-02", Name: "Backups"},
		{ID: "c3", Key: "KCTL-03", Name: "Logging"},
	}
	testRequirements = []client.ComplianceRequirement{
		{ID: "r1", FrameworkKey: iso, Code: "A.5.16"},
		{ID: "r2", FrameworkKey: iso, Code: "A.8.1"},
		{ID: "r3", FrameworkKey: iso, Code: "A.8.13", Controls: []client.ComplianceRequirementControl{{ID: "c2", Key: "KCTL-02"}}},
		{ID: "r4", FrameworkKey: iso, Code: "A.8.15", Controls: []client.ComplianceRequirementControl{{ID: "c2", Key: "KCTL-02"}, {ID: "c3", Key: "KCTL-03"}}},
	}
)

func row(line int, key, id string) MappingRow {
	return MappingRow{Line: line, ControlKey: key, ISOID: id}
}

func TestValidateMappingPlansPerControl(t *testing.T) {
	rows := []MappingRow{
		row(2, "KCTL-02", "A.8.1"),
		row(3, "kctl-01", "a.5.16"),
		row(4, "KCTL-02", "A.8.13"),
		row(5, "KCTL-01", "6.1.3"),
	}
	plan, err := ValidateMapping(rows, iso, testControls, testRequirements)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Controls) != 3 {
		t.Fatalf("controls = %+v", plan.Controls)
	}
	backups, mfa, logging := plan.Controls[0], plan.Controls[1], plan.Controls[2]
	if backups.ControlKey != "KCTL-02" || !reflect.DeepEqual(backups.Added, []string{"A.8.1"}) ||
		!reflect.DeepEqual(backups.Removed, []string{"A.8.15"}) || !reflect.DeepEqual(backups.Unchanged, []string{"A.8.13"}) ||
		!reflect.DeepEqual(backups.RequirementIDs, []string{"r2", "r3"}) {
		t.Errorf("KCTL-02 plan = %+v", backups)
	}
	if mfa.ControlKey != "KCTL-01" || !reflect.DeepEqual(mfa.Added, []string{"A.5.16"}) || len(mfa.Removed) != 0 {
		t.Errorf("KCTL-01 plan = %+v", mfa)
	}
	// KCTL-03 is not in the file, so its link to A.8.15 goes.
	if logging.ControlKey != "KCTL-03" || !logging.Unnamed || !reflect.DeepEqual(logging.Removed, []string{"A.8.15"}) ||
		len(logging.RequirementIDs) != 0 || backups.Unnamed || mfa.Unnamed {
		t.Errorf("KCTL-03 plan = %+v", logging)
	}
	if !reflect.DeepEqual(plan.Skipped, []SkippedRow{{Line: 5, ControlKey: "KCTL-01", ISOID: "6.1.3"}}) {
		t.Errorf("skipped = %+v", plan.Skipped)
	}
	want := MappingCounts{Controls: 3, ChangedControls: 3, Added: 2, Removed: 2, Unchanged: 1, Skipped: 1}
	if got := plan.Counts(); got != want {
		t.Errorf("counts = %+v", got)
	}
}

func TestValidateMappingClearsControlsNotInTheFile(t *testing.T) {
	plan, err := ValidateMapping([]MappingRow{row(2, "KCTL-01", "A.5.16")}, iso, testControls, testRequirements)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Controls) != 3 {
		t.Fatalf("controls = %+v", plan.Controls)
	}
	// KCTL-02 and KCTL-03 are linked in the framework but absent from the file: both get an empty set,
	// in the order of the control list.
	backups, logging := plan.Controls[1], plan.Controls[2]
	if backups.ControlKey != "KCTL-02" || !backups.Unnamed || !reflect.DeepEqual(backups.Removed, []string{"A.8.13", "A.8.15"}) ||
		len(backups.RequirementIDs) != 0 || backups.RequirementIDs == nil {
		t.Errorf("KCTL-02 plan = %+v", backups)
	}
	if logging.ControlKey != "KCTL-03" || !logging.Unnamed || !reflect.DeepEqual(logging.Removed, []string{"A.8.15"}) {
		t.Errorf("KCTL-03 plan = %+v", logging)
	}
	if n := plan.Counts(); n.ChangedControls != 3 || n.Removed != 3 {
		t.Errorf("counts = %+v", n)
	}
}

func TestValidateMappingClearsLinkedControlMissingFromTheList(t *testing.T) {
	requirements := []client.ComplianceRequirement{
		{ID: "r1", FrameworkKey: iso, Code: "A.5.16"},
		{ID: "r9", FrameworkKey: iso, Code: "A.8.9", Controls: []client.ComplianceRequirementControl{{ID: "c9", Key: "KCTL-09", Name: "Gone"}}},
	}
	plan, err := ValidateMapping([]MappingRow{row(2, "KCTL-01", "A.5.16")}, iso, testControls, requirements)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Controls) != 2 || plan.Controls[1].ControlID != "c9" || plan.Controls[1].ControlKey != "KCTL-09" ||
		!reflect.DeepEqual(plan.Controls[1].Removed, []string{"A.8.9"}) {
		t.Errorf("controls = %+v", plan.Controls)
	}
}

func TestValidateMappingKeepsOtherFrameworksLinks(t *testing.T) {
	requirements := append([]client.ComplianceRequirement{{ID: "n1", FrameworkKey: "NIS2", Code: "A.9.9",
		Controls: []client.ComplianceRequirementControl{{ID: "c3", Key: "KCTL-03"}}}}, testRequirements[:3]...)
	plan, err := ValidateMapping([]MappingRow{row(2, "KCTL-02", "A.8.13")}, iso, testControls, requirements)
	if err != nil {
		t.Fatal(err)
	}
	if len(plan.Controls) != 1 || plan.Controls[0].Changed() {
		t.Errorf("controls = %+v", plan.Controls)
	}
}

func TestValidateMappingControlOnlyOnClauseRowsIsSkipped(t *testing.T) {
	rows := []MappingRow{row(2, "KCTL-03", "9.2"), row(3, "kctl-03", "7.5"), row(4, "KCTL-02", "A.8.13"), row(5, "KCTL-02", "6.1.3")}
	plan, err := ValidateMapping(rows, iso, testControls, testRequirements)
	if err != nil {
		t.Fatal(err)
	}
	// KCTL-03 keeps its link to A.8.15: only KCTL-02, named on an accepted row, gets a plan.
	if len(plan.Controls) != 1 || plan.Controls[0].ControlKey != "KCTL-02" {
		t.Errorf("controls = %+v", plan.Controls)
	}
	if !reflect.DeepEqual(plan.SkippedControls, []SkippedControl{{ControlID: "c3", ControlKey: "KCTL-03", ControlName: "Logging"}}) {
		t.Errorf("skipped controls = %+v", plan.SkippedControls)
	}
	if n := plan.Counts(); n.SkippedControls != 1 || n.Skipped != 3 {
		t.Errorf("counts = %+v", n)
	}
}

func TestValidateMappingListsEveryProblem(t *testing.T) {
	rows := []MappingRow{
		row(2, "KCTL-99", "A.8.13"),
		row(3, "KCTL-01", "A.8.1"),
		row(4, "KCTL-01", "a.8.1"),
		row(5, "KCTL-01", "A.8.99"),
		row(6, "KCTL-01", "A.8"),
		row(7, "backups", "A.8.13"),
		row(8, "", "A.8.13"),
		row(9, "KCTL-01", "B.1"),
	}
	_, err := ValidateMapping(rows, iso, testControls, testRequirements)
	var mappingErr *MappingError
	if !errors.As(err, &mappingErr) {
		t.Fatalf("err = %v", err)
	}
	want := []string{
		"line 2: control KCTL-99 not found in this organization",
		"line 4: KCTL-01 a.8.1 is already on line 3",
		`line 5: "A.8.99" is not a requirement of ISO27001:2022`,
		`line 6: "A.8" is not a requirement of ISO27001:2022`,
		`line 7: "backups" is not a control key, such as KCTL-07`,
		"line 8: control_key and iso_id are both required",
		`line 9: "B.1" is not a requirement of ISO27001:2022`,
	}
	if !reflect.DeepEqual(mappingErr.Problems, want) {
		t.Errorf("problems =\n%s", strings.Join(mappingErr.Problems, "\n"))
	}
	if !strings.HasPrefix(err.Error(), "the mapping file has 7 problem(s); nothing was changed:") {
		t.Errorf("message = %s", err)
	}
}

func TestValidateMappingIgnoresOtherFrameworks(t *testing.T) {
	requirements := append([]client.ComplianceRequirement{{ID: "n1", FrameworkKey: "NIS2", Code: "A.9.9"}}, testRequirements...)
	_, err := ValidateMapping([]MappingRow{row(2, "KCTL-01", "A.9.9")}, iso, testControls, requirements)
	if err == nil {
		t.Fatal("a code of another framework was accepted")
	}
}

func TestValidateMappingSendsOtherFrameworksLinksInTheFullSet(t *testing.T) {
	requirements := append([]client.ComplianceRequirement{{ID: "n1", FrameworkKey: "NIS2", Code: "21.2.j",
		Controls: []client.ComplianceRequirementControl{{ID: "c2", Key: "KCTL-02"}}}}, testRequirements...)
	plan, err := ValidateMapping([]MappingRow{row(2, "KCTL-02", "A.5.16"), row(3, "KCTL-03", "A.8.15")}, iso, testControls, requirements)
	if err != nil {
		t.Fatal(err)
	}
	backups := plan.Controls[0]
	// The NIS2 link stays; the ISO links become exactly the file's, so A.8.13 and A.8.15 go.
	if !reflect.DeepEqual(backups.RequirementIDs, []string{"n1", "r1"}) || !reflect.DeepEqual(backups.Removed, []string{"A.8.13", "A.8.15"}) {
		t.Errorf("KCTL-02 plan = %+v", backups)
	}
	req := backups.updateRequest()
	if req.Name != "Backups" || !reflect.DeepEqual(req.RequirementIDs, []string{"n1", "r1"}) || req.Outcome != nil || req.Status != nil {
		t.Errorf("request = %+v", req)
	}
}

func TestApplyMappingRefusesUnlistedControlBeforeAnyWrite(t *testing.T) {
	requirements := []client.ComplianceRequirement{
		{ID: "r1", FrameworkKey: iso, Code: "A.5.16"},
		{ID: "r9", FrameworkKey: iso, Code: "A.8.9", Controls: []client.ComplianceRequirementControl{{ID: "c9", Key: "KCTL-09", Name: "Gone"}}},
	}
	plan, err := ValidateMapping([]MappingRow{row(2, "KCTL-01", "A.5.16")}, iso, testControls, requirements)
	if err != nil {
		t.Fatal(err)
	}
	if !plan.Controls[0].Listed || plan.Controls[1].Listed {
		t.Fatalf("controls = %+v", plan.Controls)
	}
	// A nil client proves the refusal comes before the first call.
	applied, err := ApplyMapping(nil, plan)
	if applied != 0 || err == nil || !strings.Contains(err.Error(), "control KCTL-09 is linked in ISO27001:2022 but missing from the control list") {
		t.Errorf("applied %d err %v", applied, err)
	}
}
