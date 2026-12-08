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
	want := map[string]string{"requirementIds": "[]", "assetIds": "[]", "version": "0", "weight": "0",
		"description": "null", "category": "null", "outcome": "null", "status": "null"}
	assertKeys(t, ComplianceControlUpdateRequest{}, want)
	assertKeys(t, ComplianceControlUpdateRequest{RequirementIDs: []string{}, AssetIDs: []string{}}, want)
	assertKeys(t, &ComplianceControlUpdateRequest{RequirementIDs: []string{"r1"}, AssetIDs: []string{"a1"}},
		map[string]string{"requirementIds": `["r1"]`, "assetIds": `["a1"]`})
}

func TestComplianceAssetRequestSendsRequiredLevels(t *testing.T) {
	assertKeys(t, ComplianceAssetRequest{}, map[string]string{
		"confidentiality": `""`, "integrity": `""`, "availability": `""`,
	})
}

func TestComplianceAssetUpdateRequestSendsFieldsAndZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceAssetUpdateRequest{}, map[string]string{
		"name": `""`, "confidentiality": `""`, "retirementReason": "null", "version": "0",
	})
}

func TestComplianceRiskRequestSendsZeroRatings(t *testing.T) {
	assertKeys(t, ComplianceRiskRequest{AssetIDs: []string{}}, map[string]string{
		"likelihood": "0", "impact": "0", "assetIds": "[]",
	})
}

func TestComplianceRiskUpdateRequestSendsEmptyLinksAndZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceRiskUpdateRequest{}, map[string]string{
		"title": `""`, "likelihood": "0", "assetIds": "[]", "requirementIds": "[]", "vulnerabilityIds": "[]",
		"version": "0",
	})
}

func TestComplianceEvidenceUpdateRequestSendsEmptyControlsAndZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceEvidenceUpdateRequest{}, map[string]string{
		"title": `""`, "pullRequestId": "null", "controlIds": "[]", "version": "0",
	})
}

func TestComplianceAssetReviewRequestSendsItemVersions(t *testing.T) {
	assertKeys(t, ComplianceAssetReviewRequest{Assets: []ComplianceAssetReviewItem{{AssetID: "a1"}}},
		map[string]string{"assets": `[{"assetId":"a1","version":0}]`, "partOfAssetId": "null"})
}
