package compliance

import (
	"encoding/json"
	"errors"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// errRiskNeedsAsset refuses a risk without an asset before any write: every risk is a scenario on
// at least one asset.
var errRiskNeedsAsset = errors.New("a risk needs at least one asset: give --asset KAST-03, or assetIds in the object")

// CreateRisk checks the keys of obj against the request fields and creates the risk. Without
// assetKeys it sends body, the text obj was parsed from, as it is, so that the API alone judges
// the values. With assetKeys, each is resolved through the exact key filter of the asset list,
// their ids replace any assetIds of obj, and the object is sent re-encoded.
func CreateRisk(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage,
	assetKeys []string) (client.ComplianceRisk, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceRisk{}, err
	}
	if len(assetKeys) == 0 {
		if _, ok := obj[assetIDsField]; !ok {
			return client.ComplianceRisk{}, errRiskNeedsAsset
		}
		return c.CreateComplianceRisk(body)
	}
	ids, err := assetIDsValue(c, assetKeys)
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	obj[assetIDsField] = ids
	return c.CreateComplianceRisk(obj)
}

// assetIDsValue resolves asset keys to their ids, as the JSON array the request takes.
func assetIDsValue(c *client.Client, keys []string) (json.RawMessage, error) {
	ids, err := resolveAssetIDs(c, keys)
	if err != nil {
		return nil, err
	}
	return encodeIDs(ids)
}
