package client

import (
	"encoding/json"
	"testing"
)

// assertKeys marshals body and fails unless every key in want is present with exactly that JSON
// value. The backend reads these fields as required primitives, so a zero or false value that the
// encoder dropped would be refused before the controller.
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
	assertKeys(t, ComplianceControlRequest{}, map[string]string{"weight": "0"})
}

func TestComplianceControlOutcomeRequestSendsZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceControlOutcomeRequest{Outcome: "PASS"}, map[string]string{"version": "0"})
}

func TestComplianceControlStatusRequestSendsZeroVersion(t *testing.T) {
	assertKeys(t, ComplianceControlStatusRequest{Status: "ACTIVE"}, map[string]string{"version": "0"})
}

func TestComplianceControlRequirementsRequestSendsZeroVersionAndEmptyList(t *testing.T) {
	assertKeys(t, ComplianceControlRequirementsRequest{FrameworkKey: "ISO27001:2022", RequirementIDs: []string{}},
		map[string]string{"version": "0", "requirementIds": "[]"})
}
