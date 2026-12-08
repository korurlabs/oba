package compliance

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// staleKinds names the record behind each stale-version code of the API.
var staleKinds = map[string]string{
	client.CodeComplianceControlStale:  "control",
	client.CodeComplianceAssetStale:    "asset",
	client.CodeComplianceRiskStale:     "risk",
	client.CodeComplianceEvidenceStale: "evidence item",
	client.CodeCompliancePolicyStale:   "policy",
}

// staleError is the API's refusal of a write based on an older version than the stored one:
// someone changed the record after the CLI or the user read it, and nothing was written. It
// unwraps to the API error, so the exit status stays the one of every API error.
type staleError struct {
	kind    string
	key     string
	version string
	err     *client.APIError
}

func (e *staleError) Error() string {
	if e.version == "" {
		return fmt.Sprintf("%s %s changed since you read it, run get again", e.kind, e.key)
	}
	return fmt.Sprintf("%s %s changed since you read it (now version %s), run get again", e.kind, e.key, e.version)
}

func (e *staleError) Unwrap() error {
	return e.err
}

// explainStale turns the API's stale-version refusal of a write of the record with key into a
// message that says the record changed and how to go on; any other error is returned as it is.
func explainStale(err error, key string) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	kind, ok := staleKinds[apiErr.Code]
	if !ok {
		return err
	}
	return &staleError{
		kind:    kind,
		key:     guardrail.OneLine(key),
		version: guardrail.OneLine(strings.TrimSpace(apiErr.Fields["version"])),
		err:     apiErr,
	}
}

// isStale reports whether err is the stale-version refusal explainStale made.
func isStale(err error) bool {
	var stale *staleError
	return errors.As(err, &stale)
}
