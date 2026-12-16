package compliance

import (
	"encoding/json"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// riskDraft is the approval of a risk nobody has approved yet, which takes no approval date or
// approvers.
const riskDraft = "DRAFT"

var riskUpdate = recordUpdate{kind: "risk", group: "risk", linkFields: riskLinkFields}

// UpdateRisk changes only the given keys of the risk arg names, against the version given: it
// reads the risk, lays the given keys over its stored values, null included, and sends every
// request field with PUT, since the API replaces them all. The link sets (assetIds,
// controlIds, vulnerabilityIds) go back as the detail has them unless given; assetKeys, when
// any, name assets whose ids replace assetIds, and owner, when given, is an e-mail or a user id
// whose user id replaces ownerId. The owner goes back as the detail's owner unless given. An approval of DRAFT without approvedOn or
// approvedBy clears the stored ones, which the API refuses on a draft. The bool reports whether a
// call was sent: when every given key already has its value, nothing is, and the read is the
// command's result.
func UpdateRisk(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage,
	assetKeys []string, owner string) (client.ComplianceRisk, bool, error) {
	given, refs, err := riskUpdate.check(given, fields, len(assetKeys) > 0 || strings.TrimSpace(owner) != "")
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	if err := setRiskRefs(c, given, assetKeys, owner); err != nil {
		return client.ComplianceRisk{}, false, err
	}
	current, err := ResolveRisk(c, arg)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	stored, err := withStoredOwnerID("risk", current.Raw, current.Owner.ID)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	body, changed, err := riskUpdate.merge(stored, current.ID, current.Key, given, refs, fields)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	if !changed {
		return current, false, nil
	}
	if givenString(given, "approval") == riskDraft {
		clearUnlessGiven(body, given, "approvedOn", "approvedBy")
	}
	updated, err := c.UpdateComplianceRisk(current.ID, body)
	if err != nil {
		return client.ComplianceRisk{}, false, explainStale(err, current.Key)
	}
	return updated, true, nil
}

// withStoredOwnerID is raw, the detail of a risk or an asset as read, with ownerId set to ownerID,
// its owner's id: the detail names the owner as a user object, while the update request takes the
// id, so an update that does not change the owner sends the stored one back. kind names the record
// in errors.
func withStoredOwnerID(kind string, raw json.RawMessage, ownerID string) (json.RawMessage, error) {
	values, err := storedValues(kind, raw)
	if err != nil {
		return nil, err
	}
	if _, ok := values[ownerIDField]; ok || ownerID == "" {
		return raw, nil
	}
	id, err := json.Marshal(ownerID)
	if err != nil {
		return nil, fmt.Errorf("failed to encode the owner id: %w", err)
	}
	values[ownerIDField] = id
	merged, err := json.Marshal(values)
	if err != nil {
		return nil, fmt.Errorf("failed to encode the stored %s: %w", kind, err)
	}
	return merged, nil
}
