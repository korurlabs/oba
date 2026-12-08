package compliance

import (
	"encoding/json"
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// CreateEvidence checks the keys of obj against the request fields and sends body, the text obj
// was parsed from, as it is, so that the API alone judges the values. The one exception is a
// ticket key in ticketId, such as OPS-42: it is resolved to exactly one ticket first and obj is
// sent with that ticket's id. It returns the item with the key the API gave it.
func CreateEvidence(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage) (client.ComplianceEvidence, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceEvidence{}, err
	}
	key, err := resolveEvidenceTicket(c, obj)
	if err != nil {
		return client.ComplianceEvidence{}, err
	}
	if key != "" {
		if body, err = json.Marshal(obj); err != nil {
			return client.ComplianceEvidence{}, fmt.Errorf("failed to encode the evidence: %w", err)
		}
	}
	created, err := c.CreateComplianceEvidence(body)
	if err != nil {
		return client.ComplianceEvidence{}, explainDrillTicket(err, givenTicketRef(obj, key))
	}
	return created, nil
}
