package agentrun

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/httplog"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const (
	requestTimeout  = 30 * time.Second
	currentUserPath = "/users/me"
)

// Caller sends the calls of one command in one organization. The client Connect returns is one.
type Caller interface {
	Get(path string) ([]byte, error)
	Post(path string, payload any) ([]byte, error)
}

// Connect returns the client of the commands an agent's session runs: the run commands, and
// reading and adding the comments of a ticket. On a laptop it is the signed-in client of the
// current organization. In a cloud run the VM holds no credential: the egress proxy of the cloud
// environment adds the agent token to every request to the API host, so the client sends no
// Authorization header, ignores OBA_TOKEN with a warning on warnings, and reads the agent's
// organization from /users/me. It follows no redirect either, so a run's calls only ever reach the
// API host the run chose.
func Connect(warnings io.Writer) (*client.Client, error) {
	if !machine.Cloud() {
		return session.OrganizationClient()
	}
	if session.EnvToken() != "" {
		_, _ = fmt.Fprintf(warnings, "Warning: %s is ignored in a cloud run; the environment's network secret signs the calls.\n", config.EnvToken)
	}
	baseURL := config.Resolve(config.Endpoints{}).APIURL
	if err := checkTransport(baseURL); err != nil {
		return nil, err
	}
	httpClient := &http.Client{
		Timeout:   requestTimeout,
		Transport: httplog.Transport,
		// A redirect would carry the body and the organization header of a call to wherever it
		// points, plain http included, where the proxy would add the network secret to a request
		// on the wire; the 3xx answer itself comes back as a refusal.
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}
	c := client.NewUnsigned(baseURL, "", httpClient, cloudRefusal(baseURL))
	orgID, err := organizationOf(c.Unrecorded())
	if err != nil {
		return nil, err
	}
	c.OrgID = orgID
	return c, nil
}

// checkTransport refuses a cloud call that would leave the VM unencrypted: the proxy can only add
// the network secret to a request it can see, and only https keeps it off the wire. A loopback
// address never leaves the VM.
func checkTransport(baseURL string) error {
	parsed, err := url.Parse(baseURL)
	if err != nil || parsed.Host == "" {
		return fmt.Errorf("the API address %q is not a valid URL; check %s", baseURL, config.EnvAPIURL)
	}
	if parsed.Scheme == "https" {
		return nil
	}
	if ip := net.ParseIP(parsed.Hostname()); parsed.Scheme == "http" && (parsed.Hostname() == "localhost" || (ip != nil && ip.IsLoopback())) {
		return nil
	}
	return fmt.Errorf("a cloud run calls the API over https only, and %s is not; check %s", baseURL, config.EnvAPIURL)
}

// organizationOf reads the agent's memberships from /users/me and picks the organization the
// way every command does: --org, else the chosen one, else the default one.
func organizationOf(c Caller) (string, error) {
	body, err := c.Get(currentUserPath)
	if err != nil {
		return "", fmt.Errorf("failed to read your organizations: %w", err)
	}
	var resp client.APIResponse[client.User]
	if err := json.Unmarshal(body, &resp); err != nil {
		return "", fmt.Errorf("failed to parse the user profile: %w", err)
	}
	defaultOrgID := ""
	if resp.Data.DefaultOrganizationID != nil {
		defaultOrgID = *resp.Data.DefaultOrganizationID
	}
	orgID, err := session.CurrentOrgID(defaultOrgID, resp.Data.Organizations)
	if err != nil {
		return "", err
	}
	if orgID == "" {
		return "", session.ErrNoOrganization
	}
	return orgID, nil
}

// cloudRefusal names the network secret on a 401: a cloud run has no sign-in of its own, so the
// only credential to fix is the one the proxy adds, in the settings of the cloud environment.
// Every other refusal is returned as it is.
func cloudRefusal(baseURL string) func(*client.APIError) error {
	host := baseURL
	if parsed, err := url.Parse(baseURL); err == nil && parsed.Host != "" {
		host = parsed.Host
	}
	return func(apiErr *client.APIError) error {
		if apiErr.Status != http.StatusUnauthorized {
			return apiErr
		}
		return &client.APIError{
			Status: apiErr.Status,
			Code:   apiErr.Code,
			Message: fmt.Sprintf("the API refused the network secret of this cloud environment for %s; "+
				"set a valid agent token as the network secret for %s in the environment's settings", host, host),
			Fields: apiErr.Fields,
		}
	}
}

// IsConflict reports whether err is an API 409: the run is not in a state that allows the call,
// so the session stops working on it.
func IsConflict(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict
}
