package client

import (
	"fmt"
	"net/url"
)

// FactsPath is the collection of the organization's facts.
const FactsPath = "/otak/facts"

// FactVersion is one version of a fact (FactVersionResponse). ID is the version id, the one an
// approval takes. EndDate is the last day the version holds, a date-only value (YYYY-MM-DD) in
// UTC. Source is empty in the read for public content, whose response has no such field.
type FactVersion struct {
	ID            string `json:"id"`
	Key           string `json:"key"`
	VersionNumber int    `json:"versionNumber"`
	Text          string `json:"text"`
	Source        string `json:"source"`
	EndDate       string `json:"endDate"`
	Visibility    string `json:"visibility"`
	Status        string `json:"status"`
	CreatedAt     string `json:"createdAt"`
}

// Fact is one fact with its versions in every status, highest version number first
// (FactListResponse).
type Fact struct {
	ID       string        `json:"id"`
	Key      string        `json:"key"`
	Versions []FactVersion `json:"versions"`
}

// ListFacts reads the facts that match query, each with all its versions, ordered by key; an empty
// query reads every fact. The API allows it to every member with access to Otak, never to a guest
// or an agent. The list also holds texts nobody approved: only GetFact and GetPublicFact give a
// text to state as true.
func (c *Client) ListFacts(query url.Values) ([]Fact, error) {
	return ListPages[Fact](c, FactsPath, query)
}

// GetFact reads the valid version of the fact with this key, public or internal.
func (c *Client) GetFact(key string) (FactVersion, error) {
	return c.getFactVersion(factPath(key), key)
}

// GetPublicFact reads the valid version of the fact with this key only when it is public, and
// without its source, which can be internal.
func (c *Client) GetPublicFact(key string) (FactVersion, error) {
	return c.getFactVersion(factPath(key)+"/public", key)
}

func (c *Client) getFactVersion(path, key string) (FactVersion, error) {
	body, err := c.Get(path)
	if err != nil {
		return FactVersion{}, err
	}
	return parseData[FactVersion](body, "fact "+key)
}

// ProposeFact sends a FactCreateRequest body and returns the proposed version, which counts only
// after a person approves it.
func (c *Client) ProposeFact(body any) (FactVersion, error) {
	resp, err := c.Post(FactsPath, body)
	if err != nil {
		return FactVersion{}, err
	}
	version, err := parseData[FactVersion](resp, "the proposed fact")
	if err != nil {
		return FactVersion{}, fmt.Errorf("the fact was proposed, but the response could not be read: %w", err)
	}
	return version, nil
}

// ApproveFactVersion approves the proposed version with this id and returns it; the API retires
// the approved version before it, and allows the call to organization admins and owners only.
func (c *Client) ApproveFactVersion(versionID string) (FactVersion, error) {
	resp, err := c.Post(FactsPath+"/versions/"+url.PathEscape(versionID)+"/approve", nil)
	if err != nil {
		return FactVersion{}, err
	}
	version, err := parseData[FactVersion](resp, "fact version "+versionID)
	if err != nil {
		return FactVersion{}, fmt.Errorf("fact version %s was approved, but the response could not be read: %w", versionID, err)
	}
	return version, nil
}

func factPath(key string) string {
	return FactsPath + "/" + url.PathEscape(key)
}
