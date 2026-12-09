package client

import (
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// playbooksPath is the playbook list of the organization of the X-Organization-ID header; a
// playbook belongs to no board.
const playbooksPath = kazanPath + "/playbooks"

func playbookPath(id string) string {
	return playbooksPath + "/" + url.PathEscape(id)
}

// The API's codes for a playbook: missing, deleted or of another organization; a write based on
// another version than the stored one (errorValues playbookId and version); a delete refused
// because open incident or drill tickets or alert routes use it (errorValues ticketKeys and
// alertRouteSystemKeys).
const (
	CodePlaybookNotFound = "KAZ_NOT_033"
	CodePlaybookStale    = "KAZ_STA_041"
	CodePlaybookInUse    = "KAZ_STA_042"
)

// maxPlaybookKeyLength is the longest key filter the API accepts; playbookKeyPrefix is the default
// prefix, used to show the key a bare number most likely means.
const (
	maxPlaybookKeyLength = 32
	playbookKeyPrefix    = "KPBK"
)

// PlaybookListItem is one row of the playbook list (PlaybookListResponse). UpdatedAt is an RFC
// 3339 instant.
type PlaybookListItem struct {
	ID           string `json:"id"`
	Key          string `json:"key"`
	Number       int    `json:"number"`
	Title        string `json:"title"`
	RunbookCount int    `json:"runbookCount"`
	UpdatedAt    string `json:"updatedAt"`
}

// PlaybookRunbook is one entry of a playbook, in playbook order (PlaybookRunbookResponse): the
// runbook and the plain-text condition under which the agent runs it.
type PlaybookRunbook struct {
	ID           string `json:"id"`
	RunbookID    string `json:"runbookId"`
	RunbookKey   string `json:"runbookKey"`
	RunbookTitle string `json:"runbookTitle"`
	Condition    string `json:"condition"`
}

// Playbook is one playbook with its entries (PlaybookDetailResponse). Description is nil when it
// has none; the editor fields are nil when the last editor is unknown. Version goes back with the
// next update.
type Playbook struct {
	ID                 string            `json:"id"`
	Key                string            `json:"key"`
	Number             int               `json:"number"`
	Title              string            `json:"title"`
	Description        *string           `json:"description"`
	Runbooks           []PlaybookRunbook `json:"runbooks"`
	UpdatedByID        *string           `json:"updatedById"`
	UpdatedByFirstName *string           `json:"updatedByFirstName"`
	UpdatedByLastName  *string           `json:"updatedByLastName"`
	CreatedAt          string            `json:"createdAt"`
	UpdatedAt          string            `json:"updatedAt"`
	Version            int64             `json:"version"`
}

// PlaybookRunbookRequest is one entry of a playbook write (PlaybookRunbookRequest).
type PlaybookRunbookRequest struct {
	RunbookID string `json:"runbookId"`
	Condition string `json:"condition"`
}

// PlaybookWriteRequest is the body of a playbook create (PlaybookCreateRequest) and, with
// Version, of an update (PlaybookUpdateRequest), which replaces title, description and entries as
// a whole. A nil Description has none.
type PlaybookWriteRequest struct {
	Title       string                   `json:"title"`
	Description *string                  `json:"description"`
	Runbooks    []PlaybookRunbookRequest `json:"runbooks"`
	Version     *int64                   `json:"version,omitempty"`
}

// ListPlaybooks reads the playbooks query selects (search, key, sortBy, sortDirection), by number
// unless sorted otherwise. The API answers with the whole list, not pages.
func (c *Client) ListPlaybooks(query url.Values) ([]PlaybookListItem, error) {
	body, err := c.Get(withQuery(playbooksPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]PlaybookListItem](body, "the playbooks")
}

// GetPlaybook reads playbook id with its entries and version.
func (c *Client) GetPlaybook(id string) (Playbook, error) {
	body, err := c.Get(playbookPath(id))
	if err != nil {
		return Playbook{}, err
	}
	return parseData[Playbook](body, "playbook "+id)
}

// CreatePlaybook sends a PlaybookCreateRequest and returns the playbook with the key the API gave
// it. Only an owner or admin may create one.
func (c *Client) CreatePlaybook(req PlaybookWriteRequest) (Playbook, error) {
	body, err := c.Post(playbooksPath, req)
	if err != nil {
		return Playbook{}, err
	}
	return parseData[Playbook](body, "the created playbook")
}

// UpdatePlaybook replaces title, description and entries of playbook id with a
// PlaybookUpdateRequest, which carries the version it is based on, and returns it.
func (c *Client) UpdatePlaybook(id string, req PlaybookWriteRequest) (Playbook, error) {
	body, err := c.Put(playbookPath(id), req)
	if err != nil {
		return Playbook{}, err
	}
	return parseData[Playbook](body, "the updated playbook")
}

// DeletePlaybook deletes playbook id. The API refuses it with CodePlaybookInUse while an open
// incident or drill ticket or an alert route uses it.
func (c *Client) DeletePlaybook(id string) error {
	_, err := c.Delete(playbookPath(id))
	return err
}

// errNoPlaybookKey refuses a lookup that names no playbook.
var errNoPlaybookKey = errors.New("playbook key is required, such as KPBK-01")

// ParsePlaybookKey returns the key arg names, trimmed and in upper case. A bare number is refused
// with the padded key it most likely means, as ParseRunbookKey does.
func ParsePlaybookKey(arg string) (string, error) {
	return parseOrganizationKey(arg, "playbook", playbookKeyPrefix, maxPlaybookKeyLength, errNoPlaybookKey)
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
