package client

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
)

// authRecorder is a fake Skills that records the Authorization header of every request and answers
// each one with status and body.
type authRecorder struct {
	mu      sync.Mutex
	headers []string
	status  int
	body    string
}

func (a *authRecorder) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	a.mu.Lock()
	a.headers = append(a.headers, r.Header.Get("Authorization"))
	a.mu.Unlock()
	w.WriteHeader(a.status)
	_, _ = w.Write([]byte(a.body))
}

func (a *authRecorder) seen() []string {
	a.mu.Lock()
	defer a.mu.Unlock()
	return append([]string(nil), a.headers...)
}

// proxied is NewProxied for a base URL the test knows it accepts.
func proxied(t *testing.T, baseURL string) *Client {
	t.Helper()
	c, err := NewProxied(baseURL)
	if err != nil {
		t.Fatal(err)
	}
	return c
}

// machineCalls makes one call through each way the client sends: the JSON envelope, a raw GET with
// a header of its own, and the ingest.
func machineCalls(t *testing.T, api, ingest *Client) []error {
	t.Helper()
	ctx := context.Background()
	_, err1 := api.SigningKeys(ctx)
	_, _, _, err2 := api.CurrentRelease(ctx, "https://github.com/example/app.git", `"etag"`)
	_, err3 := api.DeliveryRepositories(ctx)
	_, err4 := ingest.PostIngestBatch(ctx, []byte(`{}`))
	return []error{err1, err2, err3, err4}
}

// A call of a cloud run over plain http would cross the network in clear text; only one to a
// loopback address never leaves the VM.
func TestProxiedClient_callsOnlyHTTPSOrLoopback(t *testing.T) {
	for baseURL, ok := range map[string]bool{
		"https://skills.example.com": true,
		"http://127.0.0.1:8080":      true,
		"http://localhost:8080":      true,
		"http://[::1]:8080":          true,
		"http://skills.example.com":  false,
		"http://10.0.0.5:8080":       false,
		"skills.example.com":         false,
		"ftp://skills.example.com/x": false,
	} {
		if _, err := NewProxied(baseURL); (err == nil) != ok {
			t.Errorf("NewProxied(%q) = %v, want allowed %v", baseURL, err, ok)
		}
	}
}

// TestProxiedClient_sendsNoAuthorizationHeader checks that every machine call of a proxied client
// and a proxied ingest client goes out without an Authorization header, since the proxy adds the
// network secret.
func TestProxiedClient_sendsNoAuthorizationHeader(t *testing.T) {
	skills := &authRecorder{status: http.StatusOK, body: `{"success":true,"data":null}`}
	server := httptest.NewServer(skills)
	defer server.Close()
	for i, err := range machineCalls(t, proxied(t, server.URL), NewIngestProxied(server.URL)) {
		if err != nil {
			t.Fatalf("call %d: %v", i, err)
		}
	}
	got := skills.seen()
	if len(got) != 4 {
		t.Fatalf("Skills saw %d requests, want 4", len(got))
	}
	for i, header := range got {
		if header != "" {
			t.Errorf("request %d carried Authorization %q, want none: the proxy adds the network secret", i, header)
		}
	}
}

// TestProxiedClient_dropsAnAuthorizationHeaderACallerSet checks that a proxied client removes an
// Authorization header its caller set, so no credential on the VM reaches Skills.
func TestProxiedClient_dropsAnAuthorizationHeaderACallerSet(t *testing.T) {
	skills := &authRecorder{status: http.StatusOK, body: `{"success":true,"data":null}`}
	server := httptest.NewServer(skills)
	defer server.Close()
	header := http.Header{}
	header.Set("Authorization", "Bearer kyt_from_a_caller")
	if _, _, err := proxied(t, server.URL).raw(context.Background(), "/skills/delivery/repositories", header, maxResponseBytes); err != nil {
		t.Fatal(err)
	}
	if got := skills.seen(); len(got) != 1 || got[0] != "" {
		t.Fatalf("Authorization = %q, want none", got)
	}
}

func TestSignedClient_stillSendsTheMachineToken(t *testing.T) {
	skills := &authRecorder{status: http.StatusOK, body: `{"success":true,"data":null}`}
	server := httptest.NewServer(skills)
	defer server.Close()
	for i, err := range machineCalls(t, New(server.URL, "", ingestTokenFunc), NewIngest(server.URL, ingestTokenFunc)) {
		if err != nil {
			t.Fatalf("call %d: %v", i, err)
		}
	}
	for i, header := range skills.seen() {
		if header != "Bearer "+ingestToken {
			t.Errorf("request %d carried Authorization %q, want the machine token", i, header)
		}
	}
}

// The proxy adds the network secret by host, and a followed redirect would carry a cloud run's
// call, its body included, to another place; the 3xx answer itself must come back instead.
func TestProxiedClient_followsNoRedirectAndSendsNothingElsewhere(t *testing.T) {
	var targetHits atomic.Int32
	target := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		targetHits.Add(1)
		_, _ = w.Write([]byte(`{"success":true,"data":{}}`))
	}))
	defer target.Close()
	for _, status := range []int{301, 302, 303, 307, 308} {
		redirecting := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			http.Redirect(w, r, target.URL+r.URL.Path, status)
		}))
		api := proxied(t, redirecting.URL)
		_, postErr := api.AgentRunAction(context.Background(), "run-1", "start", map[string]string{"sessionId": "s"})
		_, getErr := api.NextAgentRun(context.Background())
		redirecting.Close()
		for name, err := range map[string]error{"POST start": postErr, "GET next": getErr} {
			var apiErr *APIError
			if !errors.As(err, &apiErr) || apiErr.Status != status {
				t.Errorf("status %d, %s: err = %#v, want the redirect itself as an APIError", status, name, err)
			}
		}
	}
	if n := targetHits.Load(); n != 0 {
		t.Errorf("the redirect target received %d requests, want none", n)
	}
}

// TestProxiedClient_aRefusalNamesTheNetworkSecret checks that a 401 to a proxied call keeps its
// status and code, is marked with the proxied host, and names the network secret for that host.
func TestProxiedClient_aRefusalNamesTheNetworkSecret(t *testing.T) {
	skills := &authRecorder{status: http.StatusUnauthorized,
		body: `{"success":false,"message":"refused","data":null,"error":{"code":"KAY_SEC_001","message":"Invalid token"}}`}
	server := httptest.NewServer(skills)
	defer server.Close()
	parsed, err := url.Parse(server.URL)
	if err != nil {
		t.Fatal(err)
	}
	for i, err := range machineCalls(t, proxied(t, server.URL), NewIngestProxied(server.URL)) {
		var apiErr *APIError
		if !errors.As(err, &apiErr) || apiErr.Status != http.StatusUnauthorized || apiErr.Code != "KAY_SEC_001" || apiErr.ProxyHost != parsed.Host {
			t.Fatalf("call %d: err = %#v, want a 401 KAY_SEC_001 marked with the host %s", i, err, parsed.Host)
		}
		if want := "network secret of this environment for " + parsed.Host; !strings.Contains(err.Error(), want) {
			t.Errorf("call %d: %q does not contain %q", i, err.Error(), want)
		}
	}
}

func TestSignedClient_aRefusalDoesNotMentionANetworkSecret(t *testing.T) {
	skills := &authRecorder{status: http.StatusUnauthorized,
		body: `{"success":false,"message":"refused","data":null,"error":{"code":"KAY_SEC_001","message":"Invalid token"}}`}
	server := httptest.NewServer(skills)
	defer server.Close()
	for i, err := range machineCalls(t, New(server.URL, "", ingestTokenFunc), NewIngest(server.URL, ingestTokenFunc)) {
		var apiErr *APIError
		if !errors.As(err, &apiErr) || apiErr.ProxyHost != "" || strings.Contains(err.Error(), "network secret") {
			t.Fatalf("call %d: err = %v", i, err)
		}
		if err.Error() != "Skills API answered 401 KAY_SEC_001: Invalid token" {
			t.Errorf("call %d: %q changed for a signed client", i, err.Error())
		}
	}
}

// TestProxiedClient_otherRefusalsKeepTheirText checks that a refusal other than a 401, here a 403,
// keeps Skills' text and does not mention the network secret.
func TestProxiedClient_otherRefusalsKeepTheirText(t *testing.T) {
	skills := &authRecorder{status: http.StatusForbidden,
		body: `{"success":false,"message":"refused","data":null,"error":{"code":"KAY_SEC_004","message":"No Skills grant"}}`}
	server := httptest.NewServer(skills)
	defer server.Close()
	_, err := proxied(t, server.URL).DeliveryRepositories(context.Background())
	if err == nil || err.Error() != "Skills API answered 403 KAY_SEC_004: No Skills grant" {
		t.Fatalf("err = %v", err)
	}
}

func TestAPIError_onlyAProxied401IsARefusedNetworkSecret(t *testing.T) {
	for _, tc := range []struct {
		err  APIError
		want bool
	}{
		{APIError{Status: http.StatusUnauthorized, ProxyHost: "skills.example.com"}, true},
		{APIError{Status: http.StatusUnauthorized}, false},
		{APIError{Status: http.StatusForbidden, ProxyHost: "skills.example.com"}, false},
	} {
		if got := tc.err.NetworkSecretRefused(); got != tc.want {
			t.Errorf("%+v: NetworkSecretRefused() = %v, want %v", tc.err, got, tc.want)
		}
	}
	refused := &APIError{Status: http.StatusUnauthorized, Code: "KAY_SEC_003", Message: "Invalid machine token", ProxyHost: "skills.example.com"}
	if want := "Skills API answered 401 KAY_SEC_003: Invalid machine token; " + RefusedNetworkSecret("skills.example.com"); refused.Error() != want {
		t.Fatalf("Error() = %q, want %q", refused.Error(), want)
	}
}

func TestNetworkSecretTexts_nameTheHostAndNoLaptopCredential(t *testing.T) {
	for _, text := range []string{RefusedNetworkSecret("skills.example.com"), FixNetworkSecret("skills.example.com")} {
		if !strings.Contains(text, "network secret") || !strings.Contains(text, "skills.example.com") {
			t.Errorf("%q does not name the network secret for the host", text)
		}
		if strings.Contains(text, "SKILLS_RECORDER_TOKEN") || strings.Contains(strings.ToLower(text), "kagi") {
			t.Errorf("%q names the credential of a laptop", text)
		}
	}
}

func TestHost_isTheHostOfTheBaseURLElseTheURLItself(t *testing.T) {
	for baseURL, want := range map[string]string{
		"https://skills.example.com":       "skills.example.com",
		"https://skills.example.com:8443/": "skills.example.com:8443",
		"http://127.0.0.1:8080/skills":     "127.0.0.1:8080",
		"skills.example.com":               "skills.example.com",
		"":                                 "",
	} {
		if got := Host(baseURL); got != want {
			t.Errorf("Host(%q) = %q, want %q", baseURL, got, want)
		}
	}
}
