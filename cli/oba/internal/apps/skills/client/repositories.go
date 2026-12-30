package client

import (
	"context"
	"encoding/json"
	"net/http"
	"net/url"
)

const (
	// CodeRepositoryExists is Skills' refusal of a connect whose remote the organization already
	// has, active or archived; errorValues carry its repositoryId and status.
	CodeRepositoryExists = "KAY_VAL_019"
	// CodeNothingApproved is Skills' refusal of a connect while no pack the repository would
	// compose (the required packs and the chosen ones), nor a pack above one, has an approved
	// version, so the repository would get no release.
	CodeNothingApproved = "KAY_CFG_038"
	// CodeNotFound is Skills' refusal of a repository or a pack the organization does not have.
	CodeNotFound = "KAY_NF_001"
	// CodePackNameTaken is Skills' refusal of a new pack whose name the organization already has.
	CodePackNameTaken = "KAY_CFG_008"
	// CodeCompositionInvalid is Skills' refusal of a pack list that names a pack twice or breaks a
	// rule of the composition; errorValues.violations lists every violation.
	CodeCompositionInvalid = "KAY_CFG_001"
	// CodePathConflict is Skills' refusal of a pack list whose packs, not on one chain, give one
	// path; errorValues.violations lists them.
	CodePathConflict = "KAY_CFG_003"
)

// RepositoryCreated is the answer of POST /skills/repositories: the connected repository and its
// first release, which Skills builds in the same transaction and never leaves out.
type RepositoryCreated struct {
	Repository Repository `json:"repository"`
	Release    Release    `json:"release"`
	// Answer is the data of Skills' answer as it was sent, so --json prints every field of it and
	// not only the ones decoded here.
	Answer json.RawMessage `json:"-"`
}

// UnmarshalJSON decodes the answer and keeps a copy of it in Answer.
func (r *RepositoryCreated) UnmarshalJSON(data []byte) error {
	type fields RepositoryCreated
	var decoded fields
	if err := json.Unmarshal(data, &decoded); err != nil {
		return err
	}
	*r = RepositoryCreated(decoded)
	r.Answer = append(json.RawMessage(nil), data...)
	return nil
}

// repositoryCreateRequest is the body of POST /skills/repositories. An empty name lets Skills take
// the last part of the remote; no packs composes the organization's required packs only.
type repositoryCreateRequest struct {
	RemoteURL string               `json:"remoteUrl"`
	Name      string               `json:"name,omitempty"`
	Packs     []repositoryPackItem `json:"packs,omitempty"`
}

// repositoryPackItem is one chosen pack of a connect. It is always composed at the repository's
// root, so it carries no folder.
type repositoryPackItem struct {
	PackID string `json:"packId"`
}

// CreateRepository connects a repository by its git remote and builds its first release from
// the organization's required packs plus packIDs, which the repository composes at its root in
// the order given (OWNER). An empty name lets Skills take the last part of the remote, and nil or
// empty packIDs sends no packs field. remoteURL must already be cleaned of credentials, since
// Skills stores and answers it.
//
// Example: CreateRepository(ctx, "https://github.com/o/api.git", "API", []string{"k1", "b1"})
// posts {"remoteUrl":"https://github.com/o/api.git","name":"API","packs":[{"packId":"k1"},{"packId":"b1"}]}.
func (c *Client) CreateRepository(ctx context.Context, remoteURL, name string, packIDs []string) (RepositoryCreated, error) {
	request := repositoryCreateRequest{RemoteURL: remoteURL, Name: name}
	for _, packID := range packIDs {
		request.Packs = append(request.Packs, repositoryPackItem{PackID: packID})
	}
	var out RepositoryCreated
	err := c.doJSON(ctx, http.MethodPost, "/skills/repositories", request, &out)
	return out, err
}

// RepositoryPacks is the pack list of a repository: the organization's required packs by name,
// then the repository's own packs in display order, and its latest release, nil while nothing it
// composes has an approved version.
type RepositoryPacks struct {
	RepositoryID string                `json:"repositoryId"`
	Packs        []RepositoryPackEntry `json:"packs"`
	Release      *Release              `json:"release"`
	// Answer is the data of Skills' answer as it was sent, so --json prints every field of it.
	Answer json.RawMessage `json:"-"`
}

// UnmarshalJSON decodes the answer and keeps a copy of it in Answer.
func (r *RepositoryPacks) UnmarshalJSON(data []byte) error {
	type fields RepositoryPacks
	var decoded fields
	if err := json.Unmarshal(data, &decoded); err != nil {
		return err
	}
	*r = RepositoryPacks(decoded)
	r.Answer = append(json.RawMessage(nil), data...)
	return nil
}

// RepositoryPackEntry is one pack a repository composes. RootPath is the folder it is mounted in,
// empty for a pack at the repository root.
type RepositoryPackEntry struct {
	ID       string `json:"id"`
	Name     string `json:"name"`
	Required bool   `json:"required"`
	RootPath string `json:"rootPath"`
}

// RepositoryPackItem is one pack of a new pack list. A nil RootPath composes the pack at the
// repository root.
type RepositoryPackItem struct {
	PackID   string  `json:"packId"`
	RootPath *string `json:"rootPath"`
}

// repositoryPackUpdateRequest is the body of PUT /skills/repositories/{id}/packs.
type repositoryPackUpdateRequest struct {
	Packs []RepositoryPackItem `json:"packs"`
}

// RepositoryPacks reads the packs a repository composes (MEMBER).
func (c *Client) RepositoryPacks(ctx context.Context, repositoryID string) (RepositoryPacks, error) {
	var out RepositoryPacks
	err := c.doJSON(ctx, http.MethodGet, "/skills/repositories/"+url.PathEscape(repositoryID)+"/packs", nil, &out)
	return out, err
}

// ReplaceRepositoryPacks replaces the repository's own packs with items, in that display order
// (OWNER). Skills stores them with a new release in one transaction; an unchanged list creates no
// release, and a composition without an approved version stores the packs without one. Nil items
// send an empty list, which composes no pack of the repository's own.
func (c *Client) ReplaceRepositoryPacks(ctx context.Context, repositoryID string, items []RepositoryPackItem) (RepositoryPacks, error) {
	request := repositoryPackUpdateRequest{Packs: items}
	if request.Packs == nil {
		request.Packs = []RepositoryPackItem{}
	}
	var out RepositoryPacks
	err := c.doJSON(ctx, http.MethodPut, "/skills/repositories/"+url.PathEscape(repositoryID)+"/packs", request, &out)
	return out, err
}
