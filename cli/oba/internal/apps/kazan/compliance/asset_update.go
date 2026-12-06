package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// assetActive is the status of an asset in use, which takes no retirement reason.
const assetActive = "ACTIVE"

// UpdateAsset changes only the given keys of the asset arg names: it reads the asset, lays the
// given keys over its stored values, null included, and sends every request field with PUT, since
// the API replaces them all. A status of ACTIVE without a retirementReason clears the stored
// reason, which the API refuses on an active asset. The bool reports whether a call was sent: when
// every given key already has its value, nothing is, and the read is the command's result.
func UpdateAsset(c *client.Client, arg string, given map[string]json.RawMessage) (client.ComplianceAsset, bool, error) {
	fields, err := checkedFields(c, AssetFields, given)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	current, err := ResolveAsset(c, arg)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	stored, err := storedValues("asset", current.Raw)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	if !changes(stored, given) {
		return current, false, nil
	}
	body, err := mergeUpdate("asset", stored, given, fields)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	if givenString(given, "status") == assetActive {
		clearUnlessGiven(body, given, "retirementReason")
	}
	updated, err := c.UpdateComplianceAsset(current.ID, body)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	return updated, true, nil
}
