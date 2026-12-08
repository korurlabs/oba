package compliance

import (
	"encoding/json"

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
// requirementIds, vulnerabilityIds) go back as the detail has them unless given; assetKeys, when
// any, name assets whose ids replace assetIds. An approval of DRAFT without approvedOn or
// approvedBy clears the stored ones, which the API refuses on a draft. The bool reports whether a
// call was sent: when every given key already has its value, nothing is, and the read is the
// command's result.
func UpdateRisk(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage,
	assetKeys []string) (client.ComplianceRisk, bool, error) {
	given, refs, err := riskUpdate.check(given, fields, len(assetKeys) > 0)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	if len(assetKeys) > 0 {
		ids, err := assetIDsValue(c, assetKeys)
		if err != nil {
			return client.ComplianceRisk{}, false, err
		}
		given[assetIDsField] = ids
	}
	current, err := ResolveRisk(c, arg)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	body, changed, err := riskUpdate.merge(current.Raw, current.ID, current.Key, given, refs, fields)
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
