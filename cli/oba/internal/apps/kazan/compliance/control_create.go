package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// CreateControl checks the keys of obj against the request fields and sends body, the text obj was
// parsed from, as it is: encoding/json only compacts a RawMessage, so every value reaches the API
// as it was given, and the API alone judges them.
func CreateControl(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage) (client.ComplianceControlDetail, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceControlDetail{}, err
	}
	return c.CreateComplianceControl(body)
}
