package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const statusField = "status"

var controlUpdate = recordUpdate{kind: "control", group: "control", linkFields: controlLinkFields}

// UpdateControl changes only the given keys of the control arg names, against the version given:
// it reads the control, lays the keys over its current values, null included, and sends every
// request field with PUT, since the API replaces them all. assetKeys, when any, name the assets
// the control protects; each is resolved through the exact key filter and their ids replace
// assetIds. The status goes only when it is given and differs from the stored one, so an outcome
// edited in a printed control still gets the status the API derives from it. The bool reports
// whether a call was sent: when every given key already has its value, nothing is, and the read is
// the command's result. A version older than the stored one is refused by the API, and the error
// says the control changed since it was read. The request replaces the control's requirement and
// asset links with the sets it carries, so unless they are given the ids of the control's detail
// are sent back, and a field edit unlinks nothing.
func UpdateControl(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage,
	assetKeys []string) (client.ComplianceControlDetail, bool, error) {
	given, refs, err := controlUpdate.check(given, fields, len(assetKeys) > 0)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	if len(assetKeys) > 0 {
		ids, err := assetIDsValue(c, assetKeys)
		if err != nil {
			return client.ComplianceControlDetail{}, false, err
		}
		given[assetIDsField] = ids
	}
	current, err := ResolveControlDetail(c, arg)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	body, changed, err := controlUpdate.merge(current.Raw, current.ID, current.Key, given, refs, fields)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	if !changed {
		return current, false, nil
	}
	dropUnchangedStatus(current.Raw, given, body)
	updated, err := c.UpdateComplianceControl(current.ID, body)
	if err != nil {
		return client.ComplianceControlDetail{}, false, explainStale(err, current.Key)
	}
	return updated, true, nil
}

// dropUnchangedStatus leaves the status out of body unless it was given with another value than
// the stored one, so the API keeps the status, or derives it from a changed outcome.
func dropUnchangedStatus(raw json.RawMessage, given, body map[string]json.RawMessage) {
	status, ok := given[statusField]
	if ok {
		var stored map[string]json.RawMessage
		if json.Unmarshal(raw, &stored) == nil && !sameJSON(stored[statusField], status) {
			return
		}
	}
	delete(body, statusField)
}
