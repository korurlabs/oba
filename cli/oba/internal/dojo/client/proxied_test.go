package client

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

// TestProxiedClientCallsOnlyHTTPSOrLoopback checks that NewProxied takes an https URL or an http
// loopback URL and refuses any other, so the proxy never adds the network secret to a request that
// leaves the machine unencrypted.
func TestProxiedClientCallsOnlyHTTPSOrLoopback(t *testing.T) {
	for url, ok := range map[string]bool{
		"https://api.korur.com": true,
		"http://127.0.0.1:8080": true,
		"http://localhost:8080": true,
		"http://[::1]:8080":     true,
		"http://api.korur.com":  false,
		"http://10.0.0.5:8080":  false,
		"api.korur.com":         false,
		"ftp://api.korur.com/x": false,
	} {
		if _, err := NewProxied(url, "", "agent token"); (err == nil) != ok {
			t.Errorf("NewProxied(%q) = %v, want allowed %v", url, err, ok)
		}
	}
}

// The proxy adds the credential, so a proxied client sends none, and a 401 names the network
// secret to fix with the code and status kept; any other refusal is returned as it is.
func TestProxiedClientSendsNoCredentialAndNamesTheSecret(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if _, sent := r.Header["Authorization"]; sent {
			t.Errorf("Authorization sent: %q", r.Header.Get("Authorization"))
		}
		switch r.URL.Path {
		case "/refused":
			w.WriteHeader(http.StatusUnauthorized)
			_, _ = w.Write([]byte(`{"success":false,"error":{"code":"KAY_SEC_003","message":"Token refused"}}`))
		case "/forbidden":
			w.WriteHeader(http.StatusForbidden)
			_, _ = w.Write([]byte(`{"success":false,"error":{"code":"APP_SEC_001","message":"No access"}}`))
		default:
			_, _ = w.Write([]byte(`{"data":1}`))
		}
	}))
	defer srv.Close()
	c, err := NewProxied(srv.URL, "", "machine token")
	if err != nil {
		t.Fatal(err)
	}

	if body, err := c.Get("/x"); err != nil || string(body) != `{"data":1}` {
		t.Errorf("body %q, err %v", body, err)
	}
	_, err = c.Get("/refused")
	host := strings.TrimPrefix(srv.URL, "http://")
	want := "KAY_SEC_003: the API refused the network secret of this cloud environment for " + host +
		"; set a valid machine token as the network secret for " + host + " in the environment's settings"
	if err == nil || err.Error() != want || ExitCode(err) != 1 {
		t.Errorf("err = %v, exit %d\nwant %s", err, ExitCode(err), want)
	}
	if _, err := c.Get("/forbidden"); err == nil || err.Error() != "APP_SEC_001: No access" || ExitCode(err) != 3 {
		t.Errorf("err = %v, exit %d", err, ExitCode(err))
	}
}

// The proxy adds the network secret by host, and a followed redirect would carry the call to
// another place; the 3xx answer itself is the refusal.
func TestProxiedClientFollowsNoRedirect(t *testing.T) {
	var elsewhere int
	target := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		elsewhere++
		_, _ = w.Write([]byte(`{"data":1}`))
	}))
	defer target.Close()
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		http.Redirect(w, r, target.URL+r.URL.Path, http.StatusTemporaryRedirect)
	}))
	defer srv.Close()
	c, err := NewProxied(srv.URL, "", "agent token")
	if err != nil {
		t.Fatal(err)
	}

	if _, err := c.Post("/x", map[string]string{"a": "b"}); err == nil {
		t.Error("a redirected call was accepted")
	}
	if elsewhere != 0 {
		t.Errorf("the redirect target received %d requests, want none", elsewhere)
	}
}

// A refusal set on a signed client rewrites its refused calls and keeps their status.
func TestWithRefusalRewritesTheRefusalsOfASignedClient(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if got := r.Header.Get("Authorization"); got != "Bearer kyt_token" {
			t.Errorf("Authorization = %q", got)
		}
		w.WriteHeader(http.StatusNotFound)
	}))
	defer srv.Close()
	c := NewWithToken(srv.URL, "", "kyt_token").WithRefusal(func(apiErr *APIError) error {
		return &APIError{Status: apiErr.Status, Message: "rewritten"}
	})

	if _, err := c.Get("/x"); err == nil || err.Error() != "rewritten" || ExitCode(err) != 2 {
		t.Errorf("err = %v, exit %d", err, ExitCode(err))
	}
}
