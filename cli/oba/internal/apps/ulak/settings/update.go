package settings

import (
	"encoding/json"
	"fmt"
	"sort"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Update sets the prefixes given as kind to prefix, such as {"POLICY": "KPOL"}, for the client's
// organization. The kinds are the ones the API lists, typed exactly as it lists them; any other
// kind, or a prefix that is not a JSON string, is refused before anything is sent. A prefix
// reaches the API as given, so the API alone decides whether it is valid and whether the caller's
// role may change it. Only the given kinds are sent; the API keeps the others. The bool reports
// whether a call was sent: when every given kind already has its prefix, nothing is, and the
// prefixes as read are returned.
func Update(c *client.Client, given map[string]json.RawMessage) ([]client.KeyPrefix, bool, error) {
	current, err := c.Unrecorded().ListKeyPrefixes()
	if err != nil {
		return nil, false, err
	}
	prefixes, err := givenPrefixes(current, given)
	if err != nil {
		return nil, false, err
	}
	if !changes(current, prefixes) {
		return current, false, nil
	}
	updated, err := c.UpdateKeyPrefixes(prefixes)
	if err != nil {
		return nil, false, err
	}
	return updated, true, nil
}

// givenPrefixes checks every given kind and prefix against the prefixes as read and returns the
// PUT list: the given kinds in the API's order, each with its prefix as given.
func givenPrefixes(current []client.KeyPrefix, given map[string]json.RawMessage) ([]client.KeyPrefix, error) {
	kinds := make([]string, 0, len(current))
	for _, p := range current {
		kinds = append(kinds, p.Kind)
	}
	values := make(map[string]string, len(given))
	keys := make([]string, 0, len(given))
	for kind := range given {
		keys = append(keys, kind)
	}
	sort.Strings(keys)
	for _, kind := range keys {
		stored := client.KeyPrefixOf(current, kind)
		if stored == "" {
			return nil, unknownKind(kind, kinds)
		}
		prefix, ok := stringValue(given[kind])
		if !ok {
			return nil, fmt.Errorf("the prefix of %s must be a JSON string, such as %q", kind, stored)
		}
		values[kind] = prefix
	}
	prefixes := make([]client.KeyPrefix, 0, len(values))
	for _, kind := range kinds {
		if prefix, ok := values[kind]; ok {
			prefixes = append(prefixes, client.KeyPrefix{Kind: kind, Prefix: prefix})
		}
	}
	return prefixes, nil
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

// changes reports whether any given prefix differs from the stored one.
func changes(current, given []client.KeyPrefix) bool {
	for _, p := range given {
		if client.KeyPrefixOf(current, p.Kind) != p.Prefix {
			return true
		}
	}
	return false
}

// unknownKind refuses kind, with the closest listed kind when there is one.
func unknownKind(kind string, kinds []string) error {
	if suggestion := apidocs.Suggest(kind, kinds); suggestion != "" {
		return fmt.Errorf("unknown kind %q. Did you mean %q?", kind, suggestion) //nolint:staticcheck // ST1005: the question is the hint
	}
	return fmt.Errorf("unknown kind %q; kinds: %s", kind, strings.Join(kinds, ", "))
}
