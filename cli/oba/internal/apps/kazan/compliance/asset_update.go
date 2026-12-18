package compliance

import (
	"encoding/json"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// assetActive is the status of an asset in use, which takes no retirement reason.
const assetActive = "ACTIVE"

var assetUpdate = recordUpdate{kind: "asset", group: "asset", linkFields: assetLinkFields}

// UpdateAsset changes only the given keys of the asset arg names, against the version given: it
// reads the asset, lays the given keys over its stored values, null included, and sends every
// request field with PUT, since the API replaces them all. owner, when given, is an e-mail or a
// user id whose user id replaces ownerId; the owner goes back as the detail's owner unless given.
// supplier, when given, is a supplier id or name whose id replaces supplierId, or NoSupplier to
// clear it; the stored supplier goes back unless given.
// A status of ACTIVE without a retirementReason clears the stored reason, which the API refuses on
// an active asset. The bool reports whether a call was sent: when every given key already has its
// value, nothing is, and the read is the command's result. A version older than the stored one is
// refused with a message that the asset changed since it was read.
func UpdateAsset(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage,
	owner, supplier string) (client.ComplianceAsset, bool, error) {
	given, refs, err := assetUpdate.check(given, fields, strings.TrimSpace(owner) != "" || strings.TrimSpace(supplier) != "")
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	if err := setOwnerID(c, given, owner); err != nil {
		return client.ComplianceAsset{}, false, err
	}
	if err := setSupplierID(c, given, supplier); err != nil {
		return client.ComplianceAsset{}, false, err
	}
	current, err := ResolveAsset(c, arg)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	stored, err := withStoredOwnerID("asset", current.Raw, current.Owner.ID)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	stored, err = withStoredSupplierID(stored, current.Supplier)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	body, changed, err := assetUpdate.merge(stored, current.ID, current.Key, given, refs, fields)
	if err != nil {
		return client.ComplianceAsset{}, false, err
	}
	if !changed {
		return current, false, nil
	}
	if givenString(given, "status") == assetActive {
		clearUnlessGiven(body, given, "retirementReason")
	}
	updated, err := c.UpdateComplianceAsset(current.ID, body)
	if err != nil {
		return client.ComplianceAsset{}, false, explainStale(err, current.Key)
	}
	return updated, true, nil
}
