package settings

import (
	"encoding/json"
	"fmt"
	"reflect"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Update changes only the given keys of the settings app keeps for the client's organization:
// it reads the settings, lays the given keys over their current values and sends every field of
// the update schema with PUT, since the API replaces them all. Values reach the API as given, so
// the API alone decides whether they are valid and whether the caller's role may change them.
// The bool reports whether a call was sent: when every given key already has its value, nothing
// is, and the settings as read are returned.
func Update(c *client.Client, app App, given map[string]json.RawMessage) (map[string]json.RawMessage, bool, error) {
	fields, err := LoadFields(c.BaseURL, app)
	if err != nil {
		return nil, false, err
	}
	if err := apidocs.CheckKeys(given, fields); err != nil {
		return nil, false, err
	}
	current, err := c.GetAppSettings(app.Path)
	if err != nil {
		return nil, false, err
	}
	if !changes(current, given) {
		return current, false, nil
	}
	body, err := mergeUpdate(app, current, given, fields)
	if err != nil {
		return nil, false, err
	}
	updated, err := c.UpdateAppSettings(app.Path, body)
	if err != nil {
		return nil, false, err
	}
	return updated, true, nil
}

// changes reports whether any given key differs from its current value. Values are compared as
// decoded JSON, so spacing and key order do not count as a change.
func changes(current, given map[string]json.RawMessage) bool {
	for key, value := range given {
		old, ok := current[key]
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

// mergeUpdate builds the PUT body: every update field with its current value and the given keys
// laid over it. A field the settings as read do not carry, and that was not given, is refused:
// the PUT would clear it without the user asking.
func mergeUpdate(app App, current, given map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, error) {
	body := make(map[string]json.RawMessage, len(fields))
	for _, field := range fields {
		if value, ok := given[field.Name]; ok {
			body[field.Name] = value
			continue
		}
		value, ok := current[field.Name]
		if !ok {
			return nil, fmt.Errorf("cannot keep field %q: the %s settings as read have no such field; give its value", field.Name, app.Name)
		}
		body[field.Name] = value
	}
	return body, nil
}
