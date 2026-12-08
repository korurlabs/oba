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

// playbooksPath is the playbook list of the organization of the X-Organization-ID header; a
// playbook belongs to no board.
const playbooksPath = kazanPath + "/playbooks"

func playbookPath(id string) string {
	return playbooksPath + "/" + url.PathEscape(id)
}

// The API's codes for a playbook: missing, deleted or of another organization; a write based on
// another version than the stored one (errorValues playbookId and version); and a delete refused
// because open drill tickets or vulnerabilities use it (errorValues ticketKeys and
// vulnerabilityKeys).
const (
	CodePlaybookNotFound = "KAZ_NOT_032"
	CodePlaybookStale    = "KAZ_STA_037"
	CodePlaybookInUse    = "KAZ_STA_040"
)

// PlaybookListItem is one row of the playbook list (PlaybookListResponse). UpdatedAt is an RFC
// 3339 instant.
type PlaybookListItem struct {
	ID        string `json:"id"`
	Key       string `json:"key"`
	Number    int    `json:"number"`
	Title     string `json:"title"`
	StepCount int    `json:"stepCount"`
	UpdatedAt string `json:"updatedAt"`
}

// PlaybookStep is one step of a playbook, in the order the agent works them (PlaybookStepResponse).
// ID is the stored step's id; an update replaces the steps as a whole, so it changes with every
// update of the steps. Command is nil for a step without a shell command.
type PlaybookStep struct {
	ID              string  `json:"id"`
	Title           string  `json:"title"`
	Instructions    string  `json:"instructions"`
	Command         *string `json:"command"`
	ExpectedOutcome string  `json:"expectedOutcome"`
}

// Playbook is one playbook with its steps (PlaybookDetailResponse). Description is nil when it
// has none; the editor fields are nil when the last editor is unknown. Version goes back with the
// next update. Values keeps every property as the API sent it, so that an update writes back the
// unchanged fields as they are, since the API replaces them all.
type Playbook struct {
	ID                 string                     `json:"id"`
	Key                string                     `json:"key"`
	Number             int                        `json:"number"`
	Title              string                     `json:"title"`
	Description        *string                    `json:"description"`
	Steps              []PlaybookStep             `json:"steps"`
	UpdatedByID        *string                    `json:"updatedById"`
	UpdatedByFirstName *string                    `json:"updatedByFirstName"`
	UpdatedByLastName  *string                    `json:"updatedByLastName"`
	CreatedAt          string                     `json:"createdAt"`
	UpdatedAt          string                     `json:"updatedAt"`
	Version            int64                      `json:"version"`
	Values             map[string]json.RawMessage `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps every property in Values.
func (p *Playbook) UnmarshalJSON(data []byte) error {
	type plain Playbook
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	if err := json.Unmarshal(data, &typed.Values); err != nil {
		return err
	}
	*p = Playbook(typed)
	return nil
}

// ListPlaybooks reads the playbooks query selects (search, key, sortBy, sortDirection), by
// number unless sorted otherwise. The API answers with the whole list, not pages.
func (c *Client) ListPlaybooks(query url.Values) ([]PlaybookListItem, error) {
	body, err := c.Get(withQuery(playbooksPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]PlaybookListItem](body, "the playbooks")
}

// GetPlaybook reads playbook id with its steps and version.
func (c *Client) GetPlaybook(id string) (Playbook, error) {
	body, err := c.Get(playbookPath(id))
	if err != nil {
		return Playbook{}, err
	}
	return parseData[Playbook](body, "playbook "+id)
}

// CreatePlaybook sends a PlaybookCreateRequest body and returns the playbook with the key the API
// gave it. Only an owner or admin may create one.
func (c *Client) CreatePlaybook(req any) (Playbook, error) {
	body, err := c.Post(playbooksPath, req)
	if err != nil {
		return Playbook{}, err
	}
	return parseData[Playbook](body, "the created playbook")
}

// UpdatePlaybook replaces title, description and steps of playbook id with a
// PlaybookUpdateRequest body, which carries the version it is based on, and returns it.
func (c *Client) UpdatePlaybook(id string, req any) (Playbook, error) {
	body, err := c.Put(playbookPath(id), req)
	if err != nil {
		return Playbook{}, err
	}
	return parseData[Playbook](body, "the updated playbook")
}

// DeletePlaybook deletes playbook id. The API refuses it with CodePlaybookInUse while an open
// drill ticket or a vulnerability uses it.
func (c *Client) DeletePlaybook(id string) error {
	_, err := c.Delete(playbookPath(id))
	return err
}

// errNoPlaybookKey refuses a lookup that names no playbook.
var errNoPlaybookKey = errors.New("playbook key is required, such as KPBK-01")

// maxPlaybookKeyLength is the longest key filter the API accepts.
const maxPlaybookKeyLength = 32

// ParsePlaybookKey returns the key arg names, trimmed and in upper case. A bare number is refused
// with the padded key it most likely means: the prefix is part of the key, and the API stores the
// number with at least two digits, so KPBK-1 would not be found.
func ParsePlaybookKey(arg string) (string, error) {
	key := strings.ToUpper(strings.TrimSpace(arg))
	if key == "" {
		return "", errNoPlaybookKey
	}
	if strings.IndexFunc(key, func(r rune) bool { return !unicode.IsDigit(r) }) < 0 {
		number := strings.TrimLeft(key, "0")
		for len(number) < 2 {
			number = "0" + number
		}
		return "", fmt.Errorf("%q is a number, not a key: pass the whole key, such as KPBK-%s", arg, number)
	}
	if len([]rune(key)) > maxPlaybookKeyLength {
		return "", fmt.Errorf("playbook key must be at most %d characters, got %d", maxPlaybookKeyLength, len([]rune(key)))
	}
	return key, nil
}

// FindPlaybookByKey finds the one playbook with the key arg names, such as KPBK-01, through the
// exact key filter of the list, never a partial search. Only a row whose key equals the key, case
// ignored, counts. None is a 404 APIError with CodePlaybookNotFound, so that it exits 2; more than
// one is refused with their ids, since a guess could change the wrong playbook. A caller that
// only looks the playbook up passes an Unrecorded client, so that the list stays out of --json.
func (c *Client) FindPlaybookByKey(arg string) (PlaybookListItem, error) {
	key, err := ParsePlaybookKey(arg)
	if err != nil {
		return PlaybookListItem{}, err
	}
	rows, err := c.ListPlaybooks(url.Values{"key": {key}})
	if err != nil {
		return PlaybookListItem{}, err
	}
	var matches []PlaybookListItem
	for _, row := range rows {
		if strings.EqualFold(row.Key, key) {
			matches = append(matches, row)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return PlaybookListItem{}, &APIError{
			Status:  http.StatusNotFound,
			Code:    CodePlaybookNotFound,
			Message: fmt.Sprintf("playbook %s not found in this organization", key),
		}
	default:
		lines := make([]string, len(matches))
		for i, row := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", row.ID, guardrail.OneLine(row.Title))
		}
		return PlaybookListItem{}, fmt.Errorf("%d playbooks have the key %s; pass the id instead:\n%s",
			len(matches), key, strings.Join(lines, "\n"))
	}
}
