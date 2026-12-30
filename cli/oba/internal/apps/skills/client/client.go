// Package client calls the Skills API under /skills of the Oba API. It is not dojo/client: every
// call carries a context deadline, because the Claude Code hooks bound each one, it is signed
// with the machine token (kyt_...) as often as with a user's sign-in, and delivery reads ETags
// and raw blobs. User calls are signed through shrine/session (see ForOrganization).
//
// Every answer is the CustomResponse wrapper
// {success, message, data, pagination, error}; a refusal carries error {code, message, errorValues}.
package client

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"time"

	dojoclient "github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/httplog"
)

// HeaderOrganizationID names the organization a user call acts in.
const HeaderOrganizationID = "X-Organization-ID"

// maxResponseBytes bounds what the client reads of one answer. A seed report of 200 sets with
// 5000 reported paths stays far below it.
const maxResponseBytes = 32 << 20

// TokenFunc returns the bearer token of the next call: a user JWT for user calls, the machine token
// (kyt_...) for the ingest and delivery calls.
type TokenFunc func(ctx context.Context) (string, error)

// APIError is a refusal of the API, with the error code and values of the CustomResponse.
type APIError struct {
	Status      int
	Code        string
	Message     string
	ErrorValues map[string]any
	// ProxyHost is the Skills host of a call that the egress proxy of a cloud run signed with the
	// environment's network secret; empty for a call the client signed itself.
	ProxyHost string
}

func (e *APIError) Error() string {
	text := fmt.Sprintf("Skills API answered %d %s: %s", e.Status, e.Code, e.Message)
	if e.Code == "" {
		text = fmt.Sprintf("Skills API answered %d: %s", e.Status, e.Message)
	}
	if e.NetworkSecretRefused() {
		// No credential is held in the VM, so the only one to fix is the network secret.
		text += "; " + RefusedNetworkSecret(e.ProxyHost)
	}
	return text
}

// NetworkSecretRefused reports whether Skills refused the network secret that the egress proxy of a
// cloud run added to the call.
func (e *APIError) NetworkSecretRefused() bool {
	return e.Status == http.StatusUnauthorized && e.ProxyHost != ""
}

// RefusedNetworkSecret says that Skills refused the network secret the egress proxy of a cloud run
// adds for host. A cloud run holds no credential of its own, so its messages name this secret
// where a laptop's name the machine token.
func RefusedNetworkSecret(host string) string {
	return "Skills refused the network secret of this environment for " + host
}

// FixNetworkSecret says how a cloud run gets a credential Skills accepts: the network secret lives
// in the settings of the cloud environment, not in the VM.
func FixNetworkSecret(host string) string {
	return "set a valid machine token as the network secret for " + host + " in the settings of this cloud environment"
}

// IsCode reports whether err is an APIError with this code.
func IsCode(err error, code string) bool {
	var apiErr *APIError
	return errors.As(err, &apiErr) && apiErr.Code == code
}

type envelope struct {
	Success    bool            `json:"success"`
	Message    string          `json:"message"`
	Data       json.RawMessage `json:"data"`
	Pagination *Pagination     `json:"pagination"`
	Error      *struct {
		Code        string         `json:"code"`
		Message     string         `json:"message"`
		ErrorValues map[string]any `json:"errorValues"`
	} `json:"error"`
}

// Pagination is the part of a list answer's paging details the client reads to walk the pages:
// Last is true on the final page, and TotalPages bounds the walk should Last never come.
type Pagination struct {
	TotalPages int  `json:"totalPages"`
	Last       bool `json:"last"`
}

// Client calls one Skills API base URL.
type Client struct {
	baseURL string
	orgID   string
	token   TokenFunc
	// proxied marks a client of a cloud run, which sends no Authorization header (see NewProxied).
	proxied bool
	http    *http.Client
}

// New returns a client. orgID may be empty for calls without an organization (/users/me, and
// the machine-token calls).
func New(baseURL, orgID string, token TokenFunc) *Client {
	return &Client{
		baseURL: strings.TrimRight(baseURL, "/"),
		orgID:   orgID,
		token:   token,
		http:    &http.Client{Timeout: 60 * time.Second, Transport: httplog.Transport},
	}
}

// NewProxied returns a client of the machine calls of a cloud run. It sends no Authorization
// header: the egress proxy of the cloud environment adds the environment's network secret to each
// request to the Skills host once the request has left the VM, so the VM never holds the machine
// token. The proxy is reached through http.DefaultTransport, which honours the proxy variables.
// baseURL must be https, or plain http to a loopback address, which never leaves the VM, so no
// call of the run crosses the network in clear text (see dojoclient.CheckProxiedTransport). It
// follows no redirect: the proxy adds the network secret by host, and a followed redirect would
// carry the body and the organization header of a call to another place, so the 3xx answer itself
// comes back as a refusal.
func NewProxied(baseURL string) (*Client, error) {
	if err := dojoclient.CheckProxiedTransport(baseURL); err != nil {
		return nil, err
	}
	c := New(baseURL, "", nil)
	c.proxied = true
	c.http.CheckRedirect = func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }
	return c, nil
}

// OrgID is the organization the client sends.
func (c *Client) OrgID() string {
	return c.orgID
}

// WithOrg returns a copy of the client that acts in another organization.
func (c *Client) WithOrg(orgID string) *Client {
	copied := *c
	copied.orgID = orgID
	return &copied
}

// doJSON sends payload as JSON (none when nil) and decodes the data of the answer into out
// (skipped when nil).
func (c *Client) doJSON(ctx context.Context, method, path string, payload, out any) error {
	var body []byte
	contentType := ""
	if payload != nil {
		encoded, err := json.Marshal(payload)
		if err != nil {
			return fmt.Errorf("encode the request to %s: %w", path, err)
		}
		body = encoded
		contentType = "application/json"
	}
	return c.do(ctx, method, path, contentType, body, out)
}

func (c *Client) do(ctx context.Context, method, path, contentType string, body []byte, out any) error {
	var reader io.Reader
	if body != nil {
		reader = bytes.NewReader(body)
	}
	req, err := http.NewRequestWithContext(ctx, method, c.baseURL+path, reader)
	if err != nil {
		return fmt.Errorf("build the request to %s: %w", path, err)
	}
	if err := c.authorize(ctx, req); err != nil {
		return err
	}
	req.Header.Set("Accept", "application/json")
	if contentType != "" {
		req.Header.Set("Content-Type", contentType)
	}
	if c.orgID != "" {
		req.Header.Set(HeaderOrganizationID, c.orgID)
	}

	resp, err := c.http.Do(req)
	if err != nil {
		return fmt.Errorf("%s %s: %w", method, c.baseURL+path, err)
	}
	defer func() { _ = resp.Body.Close() }()
	raw, err := io.ReadAll(io.LimitReader(resp.Body, maxResponseBytes))
	if err != nil {
		return fmt.Errorf("read the answer of %s %s: %w", method, path, err)
	}

	var env envelope
	decodeErr := json.Unmarshal(raw, &env)
	if resp.StatusCode < 200 || resp.StatusCode > 299 {
		apiErr := &APIError{Status: resp.StatusCode, Message: strings.TrimSpace(string(raw))}
		if decodeErr == nil && env.Error != nil {
			apiErr.Code = env.Error.Code
			apiErr.Message = env.Error.Message
			apiErr.ErrorValues = env.Error.ErrorValues
		} else if decodeErr == nil && env.Message != "" {
			apiErr.Message = env.Message
		}
		return c.refusal(apiErr)
	}
	if decodeErr != nil {
		return fmt.Errorf("parse the answer of %s %s: %w", method, path, decodeErr)
	}
	if out == nil || len(env.Data) == 0 || string(env.Data) == "null" {
		return nil
	}
	if err := json.Unmarshal(env.Data, out); err != nil {
		return fmt.Errorf("parse the data of %s %s: %w", method, path, err)
	}
	return nil
}

// authorize signs req with the client's token. A proxied client signs nothing, and drops any
// Authorization header a caller set, so the network secret the proxy adds is the only credential
// the request carries.
func (c *Client) authorize(ctx context.Context, req *http.Request) error {
	if c.proxied {
		req.Header.Del("Authorization")
		return nil
	}
	token, err := c.token(ctx)
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+token)
	return nil
}

// refusal marks a refusal of a proxied call with the Skills host, so that a 401 names the network
// secret of the environment instead of a token the VM does not have.
func (c *Client) refusal(apiErr *APIError) *APIError {
	if !c.proxied {
		return apiErr
	}
	apiErr.ProxyHost = Host(c.baseURL)
	return apiErr
}

// Host is the host of a Skills base URL, the name a cloud run's network secret is set for. A base
// URL that names no host is returned as it is, so a message still says where the call went.
func Host(baseURL string) string {
	if parsed, err := url.Parse(baseURL); err == nil && parsed.Host != "" {
		return parsed.Host
	}
	return baseURL
}
