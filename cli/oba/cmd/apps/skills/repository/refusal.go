package repository

import (
	"errors"
	"fmt"
	"net/http"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// explainRefusal says why Skills refused the connect: a 403 means the user is not an OWNER, a
// duplicate names the repository the organization already has, a connect without an approved
// version says what to do first, and a refusal with violations lists each one. Any other error
// is returned as it is.
func explainRefusal(err error) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	switch {
	case apiErr.Status == http.StatusForbidden:
		return fmt.Errorf("only an OWNER of the organization may connect a repository: %w", err)
	case apiErr.Code == client.CodeRepositoryExists:
		return fmt.Errorf("not connected: the organization already has this repository (id %s, %s): %w",
			guardrail.OneLine(errorValue(apiErr, "repositoryId")), guardrail.OneLine(errorValue(apiErr, "status")), err)
	case apiErr.Code == client.CodeNothingApproved:
		return &explained{text: "not connected: no pack the repository would compose has an approved version, so it " +
			"would get no release; approve a version of a pack and pass it with --pack, or mark a pack required", err: err}
	}
	return client.WithViolations(err)
}

// explainReplaceRefusal says why Skills refused a new pack list: a 403 means the user is not an
// OWNER, a 404 that the repository or a pack was deleted since it was looked up, and a broken rule
// of the composition lists every violation. Any other error is returned as it is.
func explainReplaceRefusal(err error) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	switch {
	case apiErr.Status == http.StatusForbidden:
		return fmt.Errorf("only an OWNER of the organization may replace the packs of a repository: %w", err)
	case apiErr.Code == client.CodeNotFound:
		return fmt.Errorf("packs not replaced: the repository or a pack no longer exists in this organization: %w", err)
	case apiErr.Code == client.CodeCompositionInvalid || apiErr.Code == client.CodePathConflict:
		return fmt.Errorf("packs not replaced: the pack list breaks a rule of the composition: %w", client.WithViolations(err))
	}
	return err
}

// errorValue is the error value key of a refusal as text, "unknown" when Skills sent none.
func errorValue(apiErr *client.APIError, key string) string {
	text, ok := apiErr.ErrorValues[key].(string)
	if !ok || text == "" {
		return "unknown"
	}
	return text
}

// explained is a refusal whose own text says all the user needs, while the API error stays
// reachable for errors.As and client.IsCode.
type explained struct {
	text string
	err  error
}

func (e *explained) Error() string {
	return e.text
}

func (e *explained) Unwrap() error {
	return e.err
}
