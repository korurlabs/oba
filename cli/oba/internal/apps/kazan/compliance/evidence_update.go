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
// stored source belongs to the old type. A ticket key in ticketId, such as OPS-42, is resolved to
// exactly one ticket before the item is read, and its id is sent. The bool reports whether a call
// was sent: when every given key already has its value, nothing is, and the read is the command's
// result.
func UpdateEvidence(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage) (client.ComplianceEvidence, bool, error) {
	given, refs, err := evidenceUpdate.check(given, fields, false)
	if err != nil {
		return client.ComplianceEvidence{}, false, err
	}
	key, err := resolveEvidenceTicket(c, given)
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
		return client.ComplianceEvidence{}, false, explainDrillTicket(explainStale(err, current.Key), storedTicketRef(current, given, key))
	}
	return updated, true, nil
}

// storedTicketRef names the ticket an update cites, for an error message: the key or id given, else
// the stored ticket's key or id.
func storedTicketRef(current client.ComplianceEvidence, given map[string]json.RawMessage, resolvedKey string) string {
	if _, ok := given[evidenceTicketField]; ok {
		return givenTicketRef(given, resolvedKey)
	}
	if current.TicketKey != nil && *current.TicketKey != "" {
		return *current.TicketKey
	}
	return deref(current.TicketID)
}
