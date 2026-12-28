// Package fact lists, reads, proposes and approves the facts of Otak: short texts with a source
// and an end date that count only after a person approved them.
package fact

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"regexp"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

const (
	codeFactNotFound   = "OTK_NOT_015"
	codeNoValidVersion = "OTK_NOT_016"
)

var keyPattern = regexp.MustCompile(`^[A-Z0-9]+(-[A-Z0-9]+)*$`)

// CheckKey refuses a malformed key before any call: in a path, an empty key or ".." would name
// another endpoint. The length limit stays with the API.
func CheckKey(key string) error {
	if !keyPattern.MatchString(key) {
		return fmt.Errorf("invalid fact key %q: use upper-case letters and digits in groups joined by single hyphens", guardrail.OneLine(key))
	}
	return nil
}

// Get reads the valid version of the fact with this key, which passed CheckKey. With public it
// reads only a public fact, without its source.
func Get(c *client.Client, key string, public bool) (client.FactVersion, error) {
	if public {
		return c.GetPublicFact(key)
	}
	return c.GetFact(key)
}

// IsNoValidFact reports whether err is the API's answer that the fact does not exist or has no
// valid version. Any other 404, such as one of a proxy, says nothing about the fact.
func IsNoValidFact(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusNotFound &&
		(apiErr.Code == codeFactNotFound || apiErr.Code == codeNoValidVersion)
}

// Propose checks the keys of obj against the request fields and sends body, the text obj was
// parsed from, so every value reaches the API as it was given.
func Propose(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage) (client.FactVersion, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.FactVersion{}, err
	}
	return c.ProposeFact(body)
}

// Approve approves exactly the version with this id, surrounding space ignored.
func Approve(c *client.Client, versionID string) (client.FactVersion, error) {
	id := strings.TrimSpace(versionID)
	if !userinput.IsID(id) {
		return client.FactVersion{}, fmt.Errorf("invalid version ID %q: use the ID that 'oba otak fact list' prints", guardrail.OneLine(id))
	}
	return c.ApproveFactVersion(id)
}
