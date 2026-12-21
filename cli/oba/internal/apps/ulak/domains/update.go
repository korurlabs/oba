package domains

import (
	"encoding/json"
	"fmt"
	"slices"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// The keys update accepts, as the request names them.
const (
	keyAllowedDomains = "allowedDomains"
	keyGuestPolicy    = "guestPolicy"
)

var updateFields = []apidocs.Field{{Name: keyAllowedDomains}, {Name: keyGuestPolicy}}

// Update lays the given keys over the client's organization's current rule and sends the whole
// rule, since the API replaces it. An unknown key is refused before the rule is read, and a value
// of the wrong JSON type before anything is sent. The domains and the guest policy reach the API as given, so the
// API alone decides whether they are valid and whether the caller's role may change them. The bool
// reports whether a call was sent: when the merged rule equals the current one, nothing is, and
// the rule as read is returned.
func Update(c *client.Client, given map[string]json.RawMessage) (client.EmailPolicy, bool, error) {
	if err := apidocs.CheckKeys(given, updateFields); err != nil {
		return client.EmailPolicy{}, false, err
	}
	current, err := c.Unrecorded().GetEmailPolicy()
	if err != nil {
		return client.EmailPolicy{}, false, err
	}
	merged, err := merge(current, given)
	if err != nil {
		return client.EmailPolicy{}, false, err
	}
	if same(current, merged) {
		return current, false, nil
	}
	updated, err := c.UpdateEmailPolicy(merged)
	if err != nil {
		return client.EmailPolicy{}, false, err
	}
	return updated, true, nil
}

// merge returns current with each given key in place of its value.
func merge(current client.EmailPolicy, given map[string]json.RawMessage) (client.EmailPolicy, error) {
	merged := current
	if raw, ok := given[keyAllowedDomains]; ok {
		domains, ok := stringList(raw)
		if !ok {
			return client.EmailPolicy{}, fmt.Errorf(`%s must be a JSON array of strings, such as ["korur.com"]; [] allows every domain`, keyAllowedDomains)
		}
		merged.AllowedDomains = domains
	}
	if raw, ok := given[keyGuestPolicy]; ok {
		policy, ok := stringValue(raw)
		if !ok {
			return client.EmailPolicy{}, fmt.Errorf("%s must be a JSON string: %q, %q or %q", keyGuestPolicy,
				client.GuestPolicyAnyDomain, client.GuestPolicyAllowedDomains, client.GuestPolicyNoGuests)
		}
		merged.GuestPolicy = policy
	}
	return merged, nil
}

// stringList is the text of a JSON array of strings; null, and an array holding anything but
// strings, are refused.
func stringList(raw json.RawMessage) ([]string, bool) {
	var values []any
	if json.Unmarshal(raw, &values) != nil || values == nil {
		return nil, false
	}
	list := make([]string, 0, len(values))
	for _, value := range values {
		text, ok := value.(string)
		if !ok {
			return nil, false
		}
		list = append(list, text)
	}
	return list, true
}

// stringValue is the text of a JSON string; null and every other JSON value are refused.
func stringValue(raw json.RawMessage) (string, bool) {
	var value any
	if json.Unmarshal(raw, &value) != nil {
		return "", false
	}
	text, ok := value.(string)
	return text, ok
}

// same reports whether two rules are equal. The API keeps the domains as a set, so their order
// does not count; a repeated domain does, so that the API refuses it instead of a silent no-op.
func same(a, b client.EmailPolicy) bool {
	left := slices.Clone(a.AllowedDomains)
	right := slices.Clone(b.AllowedDomains)
	slices.Sort(left)
	slices.Sort(right)
	return a.GuestPolicy == b.GuestPolicy && slices.Equal(left, right)
}
