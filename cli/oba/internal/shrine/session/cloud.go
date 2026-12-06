package session

import (
	"fmt"
	"io"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// networkSecretKind names what the network secret of a cloud environment holds for the API host:
// the token of the agent whose session runs there.
const networkSecretKind = "agent token"

// CloudOrganizationClient returns the client of a cloud run, a Claude Code session on the web, in
// the current organization. The VM of a cloud run holds no sign-in: the egress proxy of the cloud
// environment adds the agent's token to every request to the API host, so the client sends none
// (see client.NewProxied). Neither OBA_TOKEN nor the stored session is read, and a set OBA_TOKEN
// is named on warnings. The organization comes from GET /users/me, picked the way every command
// picks it: --org, else the chosen one, else the default one.
func CloudOrganizationClient(warnings io.Writer) (*client.Client, error) {
	if EnvToken() != "" {
		_, _ = fmt.Fprintf(warnings, "Warning: %s is ignored in a cloud run; the environment's network secret signs the calls.\n", config.EnvToken)
	}
	c, err := client.NewProxied(config.Resolve(config.Endpoints{}).APIURL, "", networkSecretKind)
	if err != nil {
		return nil, err
	}
	u, err := user(c.Unrecorded())
	if err != nil {
		return nil, err
	}
	defaultOrgID := ""
	if u.DefaultOrganizationID != nil {
		defaultOrgID = *u.DefaultOrganizationID
	}
	orgID, err := CurrentOrgID(defaultOrgID, u.Organizations)
	if err != nil {
		return nil, err
	}
	if orgID == "" {
		return nil, ErrNoOrganization
	}
	c.OrgID = orgID
	return c, nil
}
