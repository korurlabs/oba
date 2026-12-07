package client

import (
	"encoding/json"
	"testing"
)

// assertKeys marshals body and fails unless every key in want is present with exactly that JSON
// value. The backend reads these fields as required primitives or required lists, so a zero, false
// or empty value that the encoder dropped would be refused before the controller.
func assertKeys(t *testing.T, body any, want map[string]string) {
	t.Helper()
	data, err := json.Marshal(body)
	if err != nil {
		t.Fatal(err)
	}
	var got map[string]json.RawMessage
	if err := json.Unmarshal(data, &got); err != nil {
		t.Fatal(err)
	}
	for key, value := range want {
		raw, ok := got[key]
		if !ok {
			t.Errorf("%T: key %q missing in %s", body, key, data)
			continue
		}
		if string(raw) != value {
			t.Errorf("%T: %q = %s, want %s", body, key, raw, value)
		}
	}
}

func TestComplianceControlRequestSendsZeroWeight(t *testing.T) {
	assertKeys(t, ComplianceControlCreateRequest{}, map[string]string{"weight": "0"})
}

func TestComplianceControlOutcomeUpdateRequestSendsZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceControlOutcomeUpdateRequest{Outcome: "PASS"}, map[string]string{"version": "0"})
}

func TestComplianceControlStatusUpdateRequestSendsZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceControlStatusUpdateRequest{Status: "ACTIVE"}, map[string]string{"version": "0"})
}

func TestComplianceControlUpdateRequestSendsEmptyListZerosAndNulls(t *testing.T) {
	want := map[string]string{"requirementIds": "[]", "version": "0", "weight": "0", "description": "null",
		"category": "null", "outcome": "null", "status": "null"}
	assertKeys(t, ComplianceControlUpdateRequest{}, want)
	assertKeys(t, ComplianceControlUpdateRequest{RequirementIDs: []string{}}, want)
	assertKeys(t, &ComplianceControlUpdateRequest{RequirementIDs: []string{"r1"}}, map[string]string{"requirementIds": `["r1"]`})
}

func TestComplianceAssetRequestSendsRequiredLevels(t *testing.T) {
	assertKeys(t, ComplianceAssetRequest{}, map[string]string{
		"confidentiality": `""`, "integrity": `""`, "availability": `""`,
	})
}

func TestComplianceRiskRequestSendsZeroRatings(t *testing.T) {
	assertKeys(t, ComplianceRiskRequest{AssetIDs: []string{}}, map[string]string{
		"likelihood": "0", "impact": "0", "assetIds": "[]",
	})
}
