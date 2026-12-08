package client

import (
	"fmt"
	"net/url"
)

// The kinds of key an organization hands out, each with its own prefix and counter, as
// KeySequenceKind names them.
const (
	KeyKindControl       = "CONTROL"
	KeyKindAsset         = "ASSET"
	KeyKindRisk          = "RISK"
	KeyKindEvidence      = "EVIDENCE"
	KeyKindPolicy        = "POLICY"
	KeyKindVulnerability = "VULNERABILITY"
)

// KeyPrefix is the prefix the organization puts before the number of new keys of one kind
// (KeySequencePrefixResponse in a response, KeySequencePrefixRequest in an update).
type KeyPrefix struct {
	Kind   string `json:"kind"`
	Prefix string `json:"prefix"`
}

// keyPrefixesUpdateRequest is the KeySequencePrefixesUpdateRequest body.
type keyPrefixesUpdateRequest struct {
	Prefixes []KeyPrefix `json:"prefixes"`
}

// ListKeyPrefixes reads the prefix of every kind of key of the client's organization, in the
// API's order; a kind the organization never set carries its default. Any member may read them.
func (c *Client) ListKeyPrefixes() ([]KeyPrefix, error) {
	path, err := c.keySequencesPath()
	if err != nil {
		return nil, err
	}
	body, err := c.Get(path)
	if err != nil {
		return nil, err
	}
	return parseData[[]KeyPrefix](body, "the key prefixes")
}

// UpdateKeyPrefixes sets the given prefixes in one call and returns every kind's prefix as
// stored; the kinds left out keep theirs, and existing keys never change. It needs the ADMIN role.
func (c *Client) UpdateKeyPrefixes(prefixes []KeyPrefix) ([]KeyPrefix, error) {
	path, err := c.keySequencesPath()
	if err != nil {
		return nil, err
	}
	body, err := c.Put(path, keyPrefixesUpdateRequest{Prefixes: prefixes})
	if err != nil {
		return nil, err
	}
	stored, err := parseData[[]KeyPrefix](body, "the key prefixes")
	if err != nil {
		return nil, fmt.Errorf("the key prefixes were updated, but %w", err)
	}
	return stored, nil
}

// KeyPrefixOf returns the prefix of kind in prefixes, or "" when the list lacks it.
func KeyPrefixOf(prefixes []KeyPrefix, kind string) string {
	for _, p := range prefixes {
		if p.Kind == kind {
			return p.Prefix
		}
	}
	return ""
}

func (c *Client) keySequencesPath() (string, error) {
	if c.OrgID == "" {
		return "", errNoOrganization
	}
	return "/organizations/" + url.PathEscape(c.OrgID) + "/key-sequences", nil
}
