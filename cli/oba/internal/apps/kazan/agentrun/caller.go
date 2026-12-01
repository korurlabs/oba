package agentrun

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"strconv"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/httplog"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const (
	requestTimeout   = 30 * time.Second
	maxResponseBytes = 10 * 1024 * 1024
	// retryAfterDefault is the wait before the one retry of a 429 that names no Retry-After.
	retryAfterDefault = 5 * time.Second

	headerOrganizationID = "X-Organization-ID"
	contentTypeJSON      = "application/json"
	currentUserPath      = "/users/me"
)

// Caller sends the calls of one command in one organization. *client.Client is one; a cloud run
// uses a proxied caller instead (see Connect).
type Caller interface {
	Get(path string) ([]byte, error)
	Post(path string, payload any) ([]byte, error)
}

// Connect returns the caller of the run commands. On a laptop it is the signed-in client of the
// current organization. In a cloud run the VM holds no credential: the egress proxy of the cloud
// environment adds the agent token to every request to the API host, so the caller sends no
// Authorization header, ignores OBA_TOKEN with a warning on warnings, and reads the agent's
// organization from /users/me. It follows no redirect either, so a run's calls only ever reach the
// API host the run chose.
func Connect(warnings io.Writer) (Caller, error) {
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
	lookup := &proxied{baseURL: baseURL, http: httpClient, unrecorded: true}
	orgID, err := organizationOf(lookup)
	if err != nil {
		return nil, err
	}
	return &proxied{baseURL: baseURL, orgID: orgID, http: httpClient}, nil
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

// proxied calls the API from a cloud run without signing the requests itself.
type proxied struct {
	baseURL    string
	orgID      string
	http       *http.Client
	unrecorded bool
}

// Get sends a GET and returns the response body.
func (p *proxied) Get(path string) ([]byte, error) {
	return p.send(http.MethodGet, path, nil)
}

// Post sends a POST with payload encoded as JSON; nil sends no body.
func (p *proxied) Post(path string, payload any) ([]byte, error) {
	var body []byte
	if payload != nil {
		encoded, err := json.Marshal(payload)
		if err != nil {
			return nil, fmt.Errorf("failed to encode request body: %w", err)
		}
		body = encoded
	}
	return p.send(http.MethodPost, path, body)
}

func (p *proxied) send(method, path string, body []byte) ([]byte, error) {
	respBody, err := p.exchange(method, path, body, true)
	if err != nil {
		return nil, err
	}
	if !p.unrecorded {
		jsonout.Record(method, respBody)
	}
	return respBody, nil
}

// exchange sends one request with no Authorization header and retries a 429 once, as the signed
// client does.
func (p *proxied) exchange(method, path string, body []byte, allowRetry bool) ([]byte, error) {
	target := p.baseURL + path
	var reader io.Reader
	if body != nil {
		reader = bytes.NewReader(body)
	}
	req, err := http.NewRequest(method, target, reader)
	if err != nil {
		return nil, fmt.Errorf("failed to create request: %w", err)
	}
	req.Header.Set("Accept", contentTypeJSON)
	if body != nil {
		req.Header.Set("Content-Type", contentTypeJSON)
	}
	if p.orgID != "" {
		req.Header.Set(headerOrganizationID, p.orgID)
	}

	resp, err := p.http.Do(req)
	if err != nil {
		return nil, fmt.Errorf("request to %s failed: %w", target, err)
	}
	defer func() { _ = resp.Body.Close() }()
	respBody, err := io.ReadAll(io.LimitReader(resp.Body, maxResponseBytes))
	if err != nil {
		return nil, fmt.Errorf("failed to read response from %s: %w", target, err)
	}

	if resp.StatusCode == http.StatusTooManyRequests && allowRetry {
		wait := retryAfterDefault
		if seconds, parseErr := strconv.Atoi(resp.Header.Get("Retry-After")); parseErr == nil && seconds >= 0 {
			wait = time.Duration(seconds) * time.Second
		}
		time.Sleep(wait)
		return p.exchange(method, path, body, false)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, p.refusal(client.ParseError(resp.StatusCode, respBody))
	}
	return respBody, nil
}

// refusal names the network secret on a 401: a cloud run has no sign-in of its own, so the only
// credential to fix is the one the proxy adds, in the settings of the cloud environment.
func (p *proxied) refusal(apiErr *client.APIError) error {
	if apiErr.Status != http.StatusUnauthorized {
		return apiErr
	}
	host := p.baseURL
	if parsed, err := url.Parse(p.baseURL); err == nil && parsed.Host != "" {
		host = parsed.Host
	}
	return &client.APIError{
		Status: apiErr.Status,
		Code:   apiErr.Code,
		Message: fmt.Sprintf("the API refused the network secret of this cloud environment for %s; "+
			"set a valid agent token as the network secret for %s in the environment's settings", host, host),
		Fields: apiErr.Fields,
	}
}

// IsConflict reports whether err is an API 409: the run is not in a state that allows the call,
// so the session stops working on it.
func IsConflict(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict
}
