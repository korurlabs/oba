package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// evidenceSourceFields hold the source of an evidence item; only the one its type names is set.
var evidenceSourceFields = []string{"pullRequestId", "ticketId", "backupRunId"}

// UpdateEvidence changes only the given keys of the evidence item arg names: it reads the item,
// lays the given keys over its stored values, null included, and sends every request field with
// PUT, since the API replaces them all. A new type clears the source fields not given, since the
// stored source belongs to the old type. The bool reports whether a call was sent: when every given
// key already has its value, nothing is, and the read is the command's result.
func UpdateEvidence(c *client.Client, arg string, given map[string]json.RawMessage) (client.ComplianceEvidence, bool, error) {
	fields, err := checkedFields(c, EvidenceFields, given)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	current, err := ResolveEvidence(c, arg)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	stored, err := storedValues("evidence item", current.Raw)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	if !changes(stored, given) {
		return current, false, nil
	}
	body, err := mergeUpdate("evidence item", stored, given, fields)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	if newType, ok := given["type"]; ok && !sameJSON(newType, stored["type"]) {
		clearUnlessGiven(body, given, evidenceSourceFields...)
	}
	updated, err := c.UpdateComplianceEvidence(current.ID, body)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	return updated, true, nil
}
