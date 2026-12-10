package client

import (
	"context"
	"encoding/json"
	"net/http"
)

const (
	// CodeRepositoryExists is Kaya's refusal of a connect whose remote the organization already
	// has, active or archived; errorValues carry its repositoryId and status.
	CodeRepositoryExists = "KAY_VAL_019"
	// CodeNothingApproved is Kaya's refusal of a connect while no pack the repository would
	// compose (the required packs and the chosen ones), nor a pack above one, has an approved
	// version, so the repository would get no release.
	CodeNothingApproved = "KAY_CFG_038"
	// CodeNotFound is Kaya's refusal of a repository or a pack the organization does not have.
	CodeNotFound = "KAY_NF_001"
	// CodePackNameTaken is Kaya's refusal of a new pack whose name the organization already has.
	CodePackNameTaken = "KAY_CFG_008"
)

// RepositoryCreated is the answer of POST /kaya/repositories: the connected repository and its
// first release, which Kaya builds in the same transaction and never leaves out.
type RepositoryCreated struct {
	Repository Repository `json:"repository"`
	Release    Release    `json:"release"`
	// Answer is the data of Kaya's answer as it was sent, so --json prints every field of it and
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

// repositoryCreateRequest is the body of POST /kaya/repositories. An empty name lets Kaya take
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
// the order given (OWNER). An empty name lets Kaya take the last part of the remote, and nil or
// empty packIDs sends no packs field. remoteURL must already be cleaned of credentials, since
// Kaya stores and answers it.
//
// Example: CreateRepository(ctx, "https://github.com/o/api.git", "API", []string{"k1", "b1"})
// posts {"remoteUrl":"https://github.com/o/api.git","name":"API","packs":[{"packId":"k1"},{"packId":"b1"}]}.
func (c *Client) CreateRepository(ctx context.Context, remoteURL, name string, packIDs []string) (RepositoryCreated, error) {
	request := repositoryCreateRequest{RemoteURL: remoteURL, Name: name}
	for _, packID := range packIDs {
		request.Packs = append(request.Packs, repositoryPackItem{PackID: packID})
	}
	var out RepositoryCreated
	err := c.doJSON(ctx, http.MethodPost, "/kaya/repositories", request, &out)
	return out, err
}
