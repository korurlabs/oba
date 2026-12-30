package client

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/url"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// Pack is a pack of the organization, as the pack list gives it. ParentPackID is empty for a root
// pack, CurrentVersionID until a first version is approved.
type Pack struct {
	ID               string   `json:"id"`
	Name             string   `json:"name"`
	Description      string   `json:"description"`
	ParentPackID     string   `json:"parentPackId"`
	CurrentVersionID string   `json:"currentVersionId"`
	Required         bool     `json:"required"`
	MountPaths       []string `json:"mountPaths"`
	CreatedAt        string   `json:"createdAt"`
	UpdatedAt        string   `json:"updatedAt"`
}

// PackRequired is the answer of PUT /skills/packs/{id}/required: the flag after the change and the
// releases it created, one per active repository whose composition changed. An unchanged flag
// creates none.
type PackRequired struct {
	PackID       string `json:"packId"`
	Required     bool   `json:"required"`
	ReleaseCount int    `json:"releaseCount"`
}

// packRequiredRequest is the body of PUT /skills/packs/{id}/required.
type packRequiredRequest struct {
	Required bool `json:"required"`
}

// PackCreated is the answer of POST /skills/packs: the new pack, and Answer, the data of Skills'
// answer as it was sent, so --json prints every field of it and not only the ones decoded here.
type PackCreated struct {
	Pack   Pack
	Answer json.RawMessage
}

// UnmarshalJSON decodes the pack and keeps a copy of the answer in Answer.
func (p *PackCreated) UnmarshalJSON(data []byte) error {
	if err := json.Unmarshal(data, &p.Pack); err != nil {
		return err
	}
	p.Answer = append(json.RawMessage(nil), data...)
	return nil
}

// packCreateRequest is the body of POST /skills/packs. A nil description or parent sends null: Skills
// refuses a blank description, and a null parent makes a root pack.
type packCreateRequest struct {
	Name         string  `json:"name"`
	Description  *string `json:"description"`
	ParentPackID *string `json:"parentPackId"`
}

// Packs lists the packs of the organization, ordered by name (MEMBER).
func (c *Client) Packs(ctx context.Context) ([]Pack, error) {
	var out []Pack
	err := c.doJSON(ctx, http.MethodGet, "/skills/packs", nil, &out)
	return out, err
}

// SetPackRequired sets whether every repository of the organization composes the pack (OWNER).
// Skills releases every active repository whose composition changes, in one transaction, and
// refuses the change when a changed composition breaks a rule.
func (c *Client) SetPackRequired(ctx context.Context, packID string, required bool) (PackRequired, error) {
	var out PackRequired
	err := c.doJSON(ctx, http.MethodPut, "/skills/packs/"+url.PathEscape(packID)+"/required",
		packRequiredRequest{Required: required}, &out)
	return out, err
}

// CreatePack creates a pack without versions (OWNER). An empty description sends none, and an
// empty parentPackID makes a root pack instead of a child of that pack.
//
// Example: CreatePack(ctx, "web", "", "p1") posts {"name":"web","description":null,"parentPackId":"p1"}.
func (c *Client) CreatePack(ctx context.Context, name, description, parentPackID string) (PackCreated, error) {
	request := packCreateRequest{Name: name}
	if description != "" {
		request.Description = &description
	}
	if parentPackID != "" {
		request.ParentPackID = &parentPackID
	}
	var out PackCreated
	err := c.doJSON(ctx, http.MethodPost, "/skills/packs", request, &out)
	return out, err
}

// RefusalViolations reads errorValues.violations of a refusal: the rules a changed composition
// breaks, or the descendant packs that override an item of a pack about to be required. It is
// empty for any other error and for a refusal without violations.
func RefusalViolations(err error) []Violation {
	var apiErr *APIError
	if !errors.As(err, &apiErr) {
		return nil
	}
	raw, ok := apiErr.ErrorValues["violations"].([]any)
	if !ok {
		return nil
	}
	violations := make([]Violation, 0, len(raw))
	for _, value := range raw {
		entry, ok := value.(map[string]any)
		if !ok {
			continue
		}
		violation := Violation{
			Path:         stringValue(entry["path"]),
			Rule:         stringValue(entry["rule"]),
			Message:      stringValue(entry["message"]),
			RepositoryID: stringValue(entry["repositoryId"]),
			RootPath:     stringValue(entry["rootPath"]),
		}
		if owners, ok := entry["ownerIds"].([]any); ok {
			for _, owner := range owners {
				if id := stringValue(owner); id != "" {
					violation.OwnerIDs = append(violation.OwnerIDs, id)
				}
			}
		}
		violations = append(violations, violation)
	}
	return violations
}

// Refusal is Skills' refusal of a change with every violation it names. The code and message alone
// say only that a composition breaks a rule; the violations name the paths and rules to fix.
type Refusal struct {
	Err        error
	Violations []Violation
}

// Error is the refusal, then one indented line per violation, each cleaned of control characters.
func (r *Refusal) Error() string {
	var text strings.Builder
	text.WriteString(r.Err.Error())
	for _, violation := range r.Violations {
		line := violation.Rule + ": " + violation.Message
		if violation.Path != "" {
			line = violation.Path + ": " + line
		}
		text.WriteString("\n  " + guardrail.OneLine(line))
	}
	return text.String()
}

func (r *Refusal) Unwrap() error {
	return r.Err
}

// WithViolations is err as a Refusal when it carries violations, so the user sees each one, and
// err unchanged otherwise.
func WithViolations(err error) error {
	if violations := RefusalViolations(err); len(violations) > 0 {
		return &Refusal{Err: err, Violations: violations}
	}
	return err
}

// stringValue is value when it is a string, else empty: an error value of another shape only
// drops that detail of the refusal.
func stringValue(value any) string {
	text, _ := value.(string)
	return text
}
