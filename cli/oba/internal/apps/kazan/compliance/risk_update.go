package compliance

import (
	"encoding/json"
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// riskDraft is the approval of a risk nobody has approved yet, which takes no approval date or
// approvers.
const riskDraft = "DRAFT"

// UpdateRisk changes only the given keys of the risk arg names: it reads the risk, lays the given
// keys over its stored values, null included, and sends every request field with PUT, since the
// API replaces them all. The risk's assets go back as they are unless assetIds is given or
// assetKeys names assets, which then replace them. An approval of DRAFT without approvedOn or
// approvedBy clears the stored ones, which the API refuses on a draft. The bool reports whether a
// call was sent: when every given key already has its value, nothing is, and the read is the
// command's result.
func UpdateRisk(c *client.Client, arg string, given map[string]json.RawMessage, assetKeys []string) (client.ComplianceRisk, bool, error) {
	fields, err := checkedFields(c, RiskFields, given)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	current, err := ResolveRisk(c, arg)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	if len(assetKeys) > 0 {
		ids, err := assetIDsValue(c, assetKeys)
		if err != nil {
			return client.ComplianceRisk{}, false, err
		}
		given[riskAssetIDsField] = ids
	}
	stored, err := storedRisk(current)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	if !changes(stored, given) {
		return current, false, nil
	}
	body, err := mergeUpdate("risk", stored, given, fields)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	if givenString(given, "approval") == riskDraft {
		clearUnlessGiven(body, given, "approvedOn", "approvedBy")
	}
	updated, err := c.UpdateComplianceRisk(current.ID, body)
	if err != nil {
		return client.ComplianceRisk{}, false, err
	}
	return updated, true, nil
}

// storedRisk is the risk as the API sent it, with assetIds added from its assets: the response
// lists the assets, while the request takes their ids.
func storedRisk(r client.ComplianceRisk) (map[string]json.RawMessage, error) {
	stored, err := storedValues("risk", r.Raw)
	if err != nil {
		return nil, err
	}
	ids := make([]string, 0, len(r.Assets))
	for _, a := range r.Assets {
		ids = append(ids, a.ID)
	}
	value, err := json.Marshal(ids)
	if err != nil {
		return nil, fmt.Errorf("failed to encode the asset ids: %w", err)
	}
	stored[riskAssetIDsField] = value
	return stored, nil
}
