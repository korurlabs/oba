package compliance

import (
	"reflect"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestUpdateRequestKeepsOtherFrameworksLinksFromTheDetail(t *testing.T) {
	requirements := append([]client.ComplianceRequirementListItem{{ID: "n1", FrameworkKey: "NIS2", Code: "21.2.j",
		Controls: []client.ComplianceRequirementControl{{ID: "c2", Key: "KCTL-02"}}}}, testRequirements...)
	plan, err := ValidateMapping([]MappingRow{row(2, "KCTL-02", "A.5.16"), row(3, "KCTL-03", "A.8.15")}, iso, testControls, requirements)
	if err != nil {
		t.Fatal(err)
	}
	backups := plan.Controls[0]
	// The ISO links become exactly the file's, so A.8.13 and A.8.15 go.
	if !reflect.DeepEqual(backups.WantedIDs, []string{"r1"}) || !reflect.DeepEqual(backups.Removed, []string{"A.8.13", "A.8.15"}) {
		t.Errorf("KCTL-02 plan = %+v", backups)
	}
	// The detail holds the NIS2 link, the ISO links and an id the requirement list does not know: every
	// id that is not of ISO is sent back, in the detail's order, then the file's ISO ids.
	detail := client.ComplianceControlDetail{ID: "c2", Key: "KCTL-02", Name: "Backups", Expected: "Restored", Weight: 5,
		RequirementIDs: []string{"N1", "r3", "r4", "x7"}, Version: 4}
	req := backups.updateRequest(detail, plan.frameworkIDs)
	want := client.ComplianceControlUpdateRequest{Name: "Backups", Expected: "Restored", Weight: 5,
		RequirementIDs: []string{"N1", "x7", "r1"}, Version: 4}
	if !reflect.DeepEqual(req, want) {
		t.Errorf("request = %+v", req)
	}
}
