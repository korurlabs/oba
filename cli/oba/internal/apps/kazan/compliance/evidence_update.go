package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// evidenceSourceFields hold the source of an evidence item; only the one its type names is set.
var evidenceSourceFields = []string{"pullRequestId", "ticketId", "backupRunId"}

var evidenceUpdate = recordUpdate{kind: "evidence item", group: "evidence", linkFields: evidenceLinkFields}

// UpdateEvidence changes only the given keys of the evidence item arg names, against the version
// given: it reads the item, lays the given keys over its stored values, null included, and sends
// every request field with PUT, since the API replaces them all. The controls (controlIds) go back
// as the detail has them unless given. A new type clears the source fields not given, since the
// stored source belongs to the old type. The bool reports whether a call was sent: when every given
// key already has its value, nothing is, and the read is the command's result.
func UpdateEvidence(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage) (client.ComplianceEvidence, bool, error) {
	given, refs, err := evidenceUpdate.check(given, fields, false)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	current, err := ResolveEvidence(c, arg)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	body, changed, err := evidenceUpdate.merge(current.Raw, current.ID, current.Key, given, refs, fields)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	if !changed {
		return current, false, nil
	}
	if _, ok := given["type"]; ok && givenString(given, "type") != current.Type {
		clearUnlessGiven(body, given, evidenceSourceFields...)
	}
	updated, err := c.UpdateComplianceEvidence(current.ID, body)
	if err != nil {
		return client.ComplianceEvidence{}, false, explainStale(err, current.Key)
	}
	return updated, true, nil
}
