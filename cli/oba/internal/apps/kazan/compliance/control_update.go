package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// UpdateControl changes only the given keys of the control arg names: it reads the control, lays
// the given keys over its stored values, null included, and sends every request field with PUT,
// since the API replaces them all. The stored outcome goes back as it is, so a content edit never
// resets a recorded outcome. The status goes as null unless given: the API then keeps the stored
// status, or derives it when the outcome changes. The bool reports whether a call was sent: when
// every given key already has its value, nothing is, and the read is the command's result.
func UpdateControl(c *client.Client, arg string, given map[string]json.RawMessage) (client.ComplianceControl, bool, error) {
	fields, err := checkedFields(c, ControlFields, given)
	if err != nil {
		return client.ComplianceControl{}, false, err
	}
	current, err := ResolveControl(c, arg)
	if err != nil {
		return client.ComplianceControl{}, false, err
	}
	stored, err := storedValues("control", current.Raw)
	if err != nil {
		return client.ComplianceControl{}, false, err
	}
	if !changes(stored, given) {
		return current, false, nil
	}
	body, err := mergeUpdate("control", stored, given, fields)
	if err != nil {
		return client.ComplianceControl{}, false, err
	}
	clearUnlessGiven(body, given, "status")
	updated, err := c.UpdateComplianceControl(current.ID, body)
	if err != nil {
		return client.ComplianceControl{}, false, err
	}
	return updated, true, nil
}
