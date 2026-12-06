package compliance

import (
	"encoding/json"
	"fmt"
	"reflect"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// The keys of a control as 'control get --json' prints it that the update request does not take.
// They are accepted so that the printed control can be edited and piped back; id and key must
// still name the control the argument names.
const (
	readOnlyID        = "id"
	readOnlyKey       = "key"
	readOnlyNumber    = "number"
	readOnlyUpdatedAt = "updatedAt"
)

const (
	versionField = "version"
	statusField  = "status"
)

// UpdateControl changes only the given keys of the control arg names, against the version given:
// it reads the control, lays the keys over its current values, null included, and sends every
// request field with PUT, since the API replaces them all. The status goes only when it is given
// and differs from the stored one, so an outcome edited in a printed control still gets the status
// the API derives from it. The bool reports whether a call was sent: when every given key already
// has its value, nothing is, and the read is the command's result. A version older than the stored
// one is refused by the API, and the error says the control changed since it was read. The request
// replaces the control's requirement links with the requirementIds it carries, so unless the JSON
// gives that list the ids of the control's detail are sent back, and a field edit unlinks nothing.
func UpdateControl(c *client.Client, fields []apidocs.Field, arg string, given map[string]json.RawMessage) (client.ComplianceControlDetail, bool, error) {
	given, refs := splitReadOnly(given, fields)
	if err := apidocs.CheckKeys(given, fields); err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	version, ok := given[versionField]
	if !ok || !isVersion(version) {
		return client.ComplianceControlDetail{}, false, fmt.Errorf("%q is required: the control's version as "+
			"'oba kazan compliance control get <control> --json' prints it", versionField)
	}
	if len(given) == 1 {
		return client.ComplianceControlDetail{}, false, terminal.ErrNothingToUpdate
	}
	if ids, ok := given[requirementIDsField]; ok && !isIDList(ids) {
		return client.ComplianceControlDetail{}, false, fmt.Errorf("%q must be the control's full list of requirement "+
			"ids; [] unlinks all", requirementIDsField)
	}
	current, err := ResolveControlDetail(c, arg)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	stored, err := storedValues(current)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	if err := sameControl(current, stored, refs); err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	if !changes(stored, given) {
		return current, false, nil
	}
	body, err := mergeUpdate(stored, given, fields)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	updated, err := c.UpdateComplianceControl(current.ID, body)
	if err != nil {
		return client.ComplianceControlDetail{}, false, explainStale(err, current.Key)
	}
	return updated, true, nil
}

// splitReadOnly takes the keys only the read carries out of given, unless the live request schema
// takes them: number and updatedAt are dropped, and id and key are returned apart, for sameControl.
func splitReadOnly(given map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, map[string]json.RawMessage) {
	known := make(map[string]bool, len(fields))
	for _, field := range fields {
		known[field.Name] = true
	}
	rest := make(map[string]json.RawMessage, len(given))
	refs := map[string]json.RawMessage{}
	for key, value := range given {
		switch {
		case known[key]:
			rest[key] = value
		case key == readOnlyNumber || key == readOnlyUpdatedAt:
		case key == readOnlyID || key == readOnlyKey:
			refs[key] = value
		default:
			rest[key] = value
		}
	}
	return rest, refs
}

// isVersion reports whether value is a whole number of zero or more, as the API's versions are.
func isVersion(value json.RawMessage) bool {
	var v int64
	text := strings.TrimSpace(string(value))
	return text != "" && text[0] >= '0' && text[0] <= '9' && json.Unmarshal(value, &v) == nil
}

// storedValues is the control as the API sent it, one raw value per key; the detail carries the
// version and the requirement ids, so the merge sends the links back unless they are given.
func storedValues(current client.ComplianceControlDetail) (map[string]json.RawMessage, error) {
	var stored map[string]json.RawMessage
	if err := json.Unmarshal(current.Raw, &stored); err != nil {
		return nil, fmt.Errorf("failed to read control %s: %w", guardrail.OneLine(current.Key), err)
	}
	return stored, nil
}

// sameControl refuses an id or a key in the JSON that is not the control the argument names, so a
// printed control piped into the update of another one changes neither.
func sameControl(current client.ComplianceControlDetail, stored, refs map[string]json.RawMessage) error {
	for _, key := range []string{readOnlyID, readOnlyKey} {
		value, ok := refs[key]
		if !ok {
			continue
		}
		var text string
		if json.Unmarshal(value, &text) != nil || !strings.EqualFold(text, rawText(stored[key])) {
			return fmt.Errorf("the JSON has %s %s, but the argument names control %s (%s); nothing was changed",
				key, guardrail.OneLine(string(value)), guardrail.OneLine(current.Key), current.ID)
		}
	}
	return nil
}

func rawText(value json.RawMessage) string {
	var text string
	if json.Unmarshal(value, &text) != nil {
		return ""
	}
	return text
}

// changes reports whether any given key other than version differs from the control's stored
// value. Values are compared as decoded JSON, so spacing and key order do not count as a change;
// the requirement ids are compared as a set, as the API reads them.
func changes(stored, given map[string]json.RawMessage) bool {
	for key, value := range given {
		if key == versionField {
			continue
		}
		old, ok := stored[key]
		if key == requirementIDsField {
			if !ok || !sameIDSet(old, value) {
				return true
			}
			continue
		}
		if !ok || !sameJSON(old, value) {
			return true
		}
	}
	return false
}

func sameJSON(a, b json.RawMessage) bool {
	var left, right any
	if json.Unmarshal(a, &left) != nil || json.Unmarshal(b, &right) != nil {
		return false
	}
	return reflect.DeepEqual(left, right)
}

// mergeUpdate builds the PUT body: every request field with its stored value and the given keys
// laid over it, the given version included. The status is left out unless it was given with
// another value, so the API keeps it, or derives it from a changed outcome. A field the control as
// read does not carry, and that was not given, is refused: the PUT would clear it without the user
// asking.
func mergeUpdate(stored, given map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, error) {
	body := make(map[string]json.RawMessage, len(fields))
	for _, field := range fields {
		value, ok := given[field.Name]
		if field.Name == statusField {
			if ok && !sameJSON(stored[statusField], value) {
				body[statusField] = value
			}
			continue
		}
		if ok {
			body[field.Name] = value
			continue
		}
		value, ok = stored[field.Name]
		if !ok {
			return nil, fmt.Errorf("cannot keep field %q: the control as read has no such field; give its value", field.Name)
		}
		body[field.Name] = value
	}
	return body, nil
}
