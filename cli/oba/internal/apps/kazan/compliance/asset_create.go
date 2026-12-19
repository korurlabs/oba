package compliance

import (
	"encoding/json"
	"errors"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// errAssetNeedsOwner refuses an asset without an owner before any write: every asset in the
// inventory is owned by a user of the organization, who answers for its protection.
var errAssetNeedsOwner = errors.New("an asset needs an owner: give --owner with an e-mail or a user id, or ownerId in the object")

// CreateAsset checks the keys of obj against the request fields and creates the asset. Without
// owner it sends body, the text obj was parsed from, as it is, so that the API alone judges the
// values. With owner, an e-mail or a user id resolved as ResolveOwner does, its user id replaces
// any ownerId of obj; with supplier, a supplier id or name resolved as ResolveSupplier does (or
// NoSupplier for none), its id replaces any supplierId of obj; the object is then sent re-encoded.
// It returns the asset with the key the API gave it.
func CreateAsset(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage,
	owner, supplier string) (client.ComplianceAsset, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceAsset{}, err
	}
	if _, ok := obj[ownerIDField]; !ok && strings.TrimSpace(owner) == "" {
		return client.ComplianceAsset{}, errAssetNeedsOwner
	}
	if strings.TrimSpace(owner) == "" && strings.TrimSpace(supplier) == "" {
		return c.CreateComplianceAsset(body)
	}
	if err := setOwnerID(c, obj, owner); err != nil {
		return client.ComplianceAsset{}, err
	}
	if err := setSupplierID(c, obj, supplier); err != nil {
		return client.ComplianceAsset{}, err
	}
	return c.CreateComplianceAsset(obj)
}
