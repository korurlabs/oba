package compliance

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

var policyUpdate = recordUpdate{kind: "policy", group: "policy", linkFields: policyLinkFields}

// UpdatePolicy changes only the given keys of the policy arg names, against the version given: it
// reads the policy, lays the given keys over its stored values and sends every request field with
// PUT, since the API replaces them all. The text of a body file replaces the body; the controls
// (controlIds) go back as the detail has them unless given or named with --control, and the owner
// goes back as the detail's owner unless ownerId is given or --owner names one. The bool
// reports whether a call was sent: when every given key already has its value, nothing is, and the read is the
// command's result.
func UpdatePolicy(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage,
	extras PolicyExtras) (client.CompliancePolicy, bool, error) {
	if err := extras.applyBody(given); err != nil {
		return client.CompliancePolicy{}, false, err
	}
	given, refs, err := policyUpdate.check(given, fields, len(extras.Controls) > 0 || extras.hasOwner())
	if err != nil {
		return client.CompliancePolicy{}, false, err
	}
	if err := setOwnerID(c, given, extras.Owner); err != nil {
		return client.CompliancePolicy{}, false, err
	}
	if len(extras.Controls) > 0 {
		ids, err := controlIDsValue(c, extras.Controls)
		if err != nil {
			return client.CompliancePolicy{}, false, err
		}
		given[controlIDsField] = ids
	}
	current, err := ResolvePolicy(c, arg)
	if err != nil {
		return client.CompliancePolicy{}, false, err
	}
	stored, err := withStoredOwnerID("policy", current.Raw, current.Owner.ID)
	if err != nil {
		return client.CompliancePolicy{}, false, err
	}
	body, changed, err := policyUpdate.merge(stored, current.ID, current.Key, given, refs, fields)
	if err != nil {
		return client.CompliancePolicy{}, false, err
	}
	if !changed {
		return current, false, nil
	}
	updated, err := c.UpdateCompliancePolicy(current.ID, body)
	if err != nil {
		return client.CompliancePolicy{}, false, explainStale(err, current.Key)
	}
	return updated, true, nil
}
