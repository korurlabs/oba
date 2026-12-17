package client

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"strings"
	"unicode"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// runbooksPath is the runbook list of the organization of the X-Organization-ID header; a
// runbook belongs to no board.
const runbooksPath = kazanPath + "/runbooks"

func runbookPath(id string) string {
	return runbooksPath + "/" + url.PathEscape(id)
}

// The API's codes for a runbook: missing, deleted or of another organization; a write based on
// another version than the stored one (errorValues runbookId and version); and a delete refused
// because open drill tickets, vulnerabilities or playbooks use it (errorValues ticketKeys,
// vulnerabilityKeys and playbookKeys). A write naming a control that is no control of the
// organization is refused with CodeRunbookControlNotFound (errorValues controlIds), and one naming
// an asset that is no active inventory asset of it with CodeRunbookAssetNotLinkable (errorValues
// assetIds).
const (
	CodeRunbookNotFound         = "KAZ_NOT_032"
	CodeRunbookStale            = "KAZ_STA_037"
	CodeRunbookInUse            = "KAZ_STA_040"
	CodeRunbookControlNotFound  = "KAZ_VAL_106"
	CodeRunbookAssetNotLinkable = "KAZ_VAL_107"
)

// RunbookListItem is one row of the runbook list (RunbookListResponse). UpdatedAt is an RFC
// 3339 instant.
type RunbookListItem struct {
	ID        string `json:"id"`
	Key       string `json:"key"`
	Number    int    `json:"number"`
	Title     string `json:"title"`
	StepCount int    `json:"stepCount"`
	UpdatedAt string `json:"updatedAt"`
}

// RunbookStep is one step of a runbook, in the order the agent works them (RunbookStepResponse).
// ID is the stored step's id; an update replaces the steps as a whole, so it changes with every
// update of the steps. Command is nil for a step without a shell command.
type RunbookStep struct {
	ID              string  `json:"id"`
	Title           string  `json:"title"`
	Instructions    string  `json:"instructions"`
	Command         *string `json:"command"`
	ExpectedOutcome string  `json:"expectedOutcome"`
}

// Runbook is one runbook with its steps (RunbookDetailResponse). Controls are the controls it
// implements and Assets the inventory assets it acts on, each empty when none; every write sends
// both sets whole, as controlIds and assetIds. Description is nil when it has none; the editor fields are nil when the last editor is unknown. Version goes back with the
// next update. Values keeps every property as the API sent it, so that an update writes back the
// unchanged fields as they are, since the API replaces them all.
type Runbook struct {
	ID                 string                         `json:"id"`
	Key                string                         `json:"key"`
	Number             int                            `json:"number"`
	Title              string                         `json:"title"`
	Description        *string                        `json:"description"`
	Steps              []RunbookStep                  `json:"steps"`
	Controls           []ComplianceRequirementControl `json:"controls"`
	Assets             []ComplianceAssetSummary       `json:"assets"`
	UpdatedByID        *string                        `json:"updatedById"`
	UpdatedByFirstName *string                        `json:"updatedByFirstName"`
	UpdatedByLastName  *string                        `json:"updatedByLastName"`
	CreatedAt          string                         `json:"createdAt"`
	UpdatedAt          string                         `json:"updatedAt"`
	Version            int64                          `json:"version"`
	Values             map[string]json.RawMessage     `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps every property in Values.
func (p *Runbook) UnmarshalJSON(data []byte) error {
	type plain Runbook
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	if err := json.Unmarshal(data, &typed.Values); err != nil {
		return err
	}
	*p = Runbook(typed)
	return nil
}

// ListRunbooks reads the runbooks query selects (search, key, sortBy, sortDirection), by
// number unless sorted otherwise. The API answers with the whole list, not pages.
func (c *Client) ListRunbooks(query url.Values) ([]RunbookListItem, error) {
	body, err := c.Get(withQuery(runbooksPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]RunbookListItem](body, "the runbooks")
}

// GetRunbook reads runbook id with its steps and version.
func (c *Client) GetRunbook(id string) (Runbook, error) {
	body, err := c.Get(runbookPath(id))
	if err != nil {
		return Runbook{}, err
	}
	return parseData[Runbook](body, "runbook "+id)
}

// CreateRunbook sends a RunbookCreateRequest body and returns the runbook with the key the API
// gave it. Only an owner or admin may create one.
func (c *Client) CreateRunbook(req any) (Runbook, error) {
	body, err := c.Post(runbooksPath, req)
	if err != nil {
		return Runbook{}, err
	}
	return parseData[Runbook](body, "the created runbook")
}

// UpdateRunbook replaces title, description, steps, controls and assets of runbook id with a
// RunbookUpdateRequest body, which carries the version it is based on, and returns it.
func (c *Client) UpdateRunbook(id string, req any) (Runbook, error) {
	body, err := c.Put(runbookPath(id), req)
	if err != nil {
		return Runbook{}, err
	}
	return parseData[Runbook](body, "the updated runbook")
}

// DeleteRunbook deletes runbook id. The API refuses it with CodeRunbookInUse while an open
// drill ticket, a vulnerability or a playbook uses it.
func (c *Client) DeleteRunbook(id string) error {
	_, err := c.Delete(runbookPath(id))
	return err
}

// errNoRunbookKey refuses a lookup that names no runbook.
var errNoRunbookKey = errors.New("runbook key is required, such as KRBK-01")

// maxRunbookKeyLength is the longest key filter the API accepts.
const maxRunbookKeyLength = 32

// ParseRunbookKey returns the key arg names, trimmed and in upper case. A bare number is refused
// with the padded key it most likely means: the prefix is part of the key, and the API stores the
// number with at least two digits, so KRBK-1 would not be found.
func ParseRunbookKey(arg string) (string, error) {
	return parseOrganizationKey(arg, "runbook", "KRBK", maxRunbookKeyLength, errNoRunbookKey)
}

// parseOrganizationKey returns the key arg names, trimmed and in upper case, for a row of the
// organization whose keys carry prefix, such as KRBK; noun names the row in errors and empty is
// returned for a blank arg. A bare number is refused with the padded key it most likely means.
func parseOrganizationKey(arg, noun, prefix string, maxLength int, empty error) (string, error) {
	key := strings.ToUpper(strings.TrimSpace(arg))
	if key == "" {
		return "", empty
	}
	if strings.IndexFunc(key, func(r rune) bool { return !unicode.IsDigit(r) }) < 0 {
		number := strings.TrimLeft(key, "0")
		for len(number) < 2 {
			number = "0" + number
		}
		return "", fmt.Errorf("%q is a number, not a key: pass the whole key, such as %s-%s", arg, prefix, number)
	}
	if len([]rune(key)) > maxLength {
		return "", fmt.Errorf("%s key must be at most %d characters, got %d", noun, maxLength, len([]rune(key)))
	}
	return key, nil
}

// FindRunbookByKey finds the one runbook with the key arg names, such as KRBK-01, through the
// exact key filter of the list, never a partial search. Only a row whose key equals the key, case
// ignored, counts. None is a 404 APIError with CodeRunbookNotFound, so that it exits 2; more than
// one is refused with their ids, since a guess could change the wrong runbook. A caller that
// only looks the runbook up passes an Unrecorded client, so that the list stays out of --json.
func (c *Client) FindRunbookByKey(arg string) (RunbookListItem, error) {
	key, err := ParseRunbookKey(arg)
	if err != nil {
		return RunbookListItem{}, err
	}
	rows, err := c.ListRunbooks(url.Values{"key": {key}})
	if err != nil {
		return RunbookListItem{}, err
	}
	var matches []RunbookListItem
	for _, row := range rows {
		if strings.EqualFold(row.Key, key) {
			matches = append(matches, row)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return RunbookListItem{}, &APIError{
			Status:  http.StatusNotFound,
			Code:    CodeRunbookNotFound,
			Message: fmt.Sprintf("runbook %s not found in this organization", key),
		}
	default:
		lines := make([]string, len(matches))
		for i, row := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", row.ID, guardrail.OneLine(row.Title))
		}
		return RunbookListItem{}, fmt.Errorf("%d runbooks have the key %s; pass the id instead:\n%s",
			len(matches), key, strings.Join(lines, "\n"))
	}
}
