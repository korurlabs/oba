package client

import (
	"context"
	"encoding/json"
	"net/http"
)

const (
	// CodeRepositoryExists is Kaya's refusal of a connect whose remote the organization already
	// has, active or archived; errorValues carry its repositoryId and status.
	CodeRepositoryExists = "KAY_VAL_018"
	// CodeNothingApproved is Kaya's refusal of a connect while no required pack, nor a pack above
	// one, has an approved version, so the repository would get no release.
	CodeNothingApproved = "KAY_CFG_038"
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
// the last part of the remote.
type repositoryCreateRequest struct {
	RemoteURL string `json:"remoteUrl"`
	Name      string `json:"name,omitempty"`
}

// CreateRepository connects a repository by its git remote and builds its first release from
// the organization's required packs (OWNER). remoteURL must already be cleaned of credentials,
// since Kaya stores and answers it.
func (c *Client) CreateRepository(ctx context.Context, remoteURL, name string) (RepositoryCreated, error) {
	var out RepositoryCreated
	err := c.doJSON(ctx, http.MethodPost, "/kaya/repositories",
		repositoryCreateRequest{RemoteURL: remoteURL, Name: name}, &out)
	return out, err
}
