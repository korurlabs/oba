package client

import (
	"fmt"
	"net"
	"net/http"
	"net/url"

	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/httplog"
)

// NewProxied returns a client of a cloud run, a Claude Code session on the web, whose VM holds no
// credential: the egress proxy of the cloud environment adds the environment's network secret to
// each request to the API host once the request has left the VM. The client sends no
// Authorization header, calls the API over https only, or on a loopback address, which never
// leaves the VM, and follows no redirect. secret names what the network secret holds, such as
// "agent token": a 401 says to set a valid one for the API host in the environment's settings.
// orgID may be empty, as for NewUnsigned.
func NewProxied(baseURL, orgID, secret string) (*Client, error) {
	if err := checkProxiedTransport(baseURL); err != nil {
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
	return NewUnsigned(baseURL, orgID, httpClient, proxiedRefusal(baseURL, secret)), nil
}

// checkProxiedTransport refuses a cloud call that would leave the VM unencrypted: the proxy can
// only add the network secret to a request it can see, and only https keeps it off the wire. A
// loopback address never leaves the VM.
func checkProxiedTransport(baseURL string) error {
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

// proxiedRefusal names the network secret on a 401: a cloud run has no sign-in of its own, so the
// only credential to fix is the one the proxy adds, in the settings of the cloud environment.
// Every other refusal is returned as it is.
func proxiedRefusal(baseURL, secret string) func(*APIError) error {
	host := baseURL
	if parsed, err := url.Parse(baseURL); err == nil && parsed.Host != "" {
		host = parsed.Host
	}
	return func(apiErr *APIError) error {
		if apiErr.Status != http.StatusUnauthorized {
			return apiErr
		}
		return &APIError{
			Status: apiErr.Status,
			Code:   apiErr.Code,
			Message: fmt.Sprintf("the API refused the network secret of this cloud environment for %s; "+
				"set a valid %s as the network secret for %s in the environment's settings", host, secret, host),
			Fields: apiErr.Fields,
		}
	}
}
