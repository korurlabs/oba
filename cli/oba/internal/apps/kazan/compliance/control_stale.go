package compliance

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// staleControlError is the API's refusal of a control write based on an older version than the
// stored one: someone changed the control after the CLI or the user read it, and nothing was
// written. It unwraps to the API error, so the exit status stays the one of every API error.
type staleControlError struct {
	key     string
	version string
	err     *client.APIError
}

func (e *staleControlError) Error() string {
	if e.version == "" {
		return fmt.Sprintf("control %s changed since you read it, run get again", e.key)
	}
	return fmt.Sprintf("control %s changed since you read it (now version %s), run get again", e.key, e.version)
}

func (e *staleControlError) Unwrap() error {
	return e.err
}

// explainStale turns the API's stale-version refusal of a write of the control with key into a
// message that says the control changed and how to go on; any other error is returned as it is.
func explainStale(err error, key string) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) || apiErr.Code != client.CodeComplianceControlStale {
		return err
	}
	return &staleControlError{
		key:     guardrail.OneLine(key),
		version: guardrail.OneLine(strings.TrimSpace(apiErr.Fields["version"])),
		err:     apiErr,
	}
}

// isStale reports whether err is the stale-version refusal explainStale made.
func isStale(err error) bool {
	var stale *staleControlError
	return errors.As(err, &stale)
}
