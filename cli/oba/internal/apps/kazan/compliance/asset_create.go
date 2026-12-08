package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// CreateAsset checks the keys of obj against the request fields and sends body, the text obj was
// parsed from, as it is, so that the API alone judges the values. It returns the asset with the
// key the API gave it.
func CreateAsset(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage) (client.ComplianceAsset, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceAsset{}, err
	}
	return c.CreateComplianceAsset(body)
}
