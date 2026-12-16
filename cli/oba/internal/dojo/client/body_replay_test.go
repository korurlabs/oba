package client

import (
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// capturingTransport keeps the last request it sends, so a test can call its GetBody after the
// original body has been consumed.
type capturingTransport struct {
	last *http.Request
}

func (t *capturingTransport) RoundTrip(req *http.Request) (*http.Response, error) {
	t.last = req
	return http.DefaultTransport.RoundTrip(req)
}

// bodyRecordingServer answers every request with an empty data envelope and keeps the body it
// received.
func bodyRecordingServer(t *testing.T, received *string) *httptest.Server {
	t.Helper()
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		data, err := io.ReadAll(r.Body)
		if err != nil {
			t.Errorf("read request body: %v", err)
		}
		*received = string(data)
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"data":{}}`))
	}))
	t.Cleanup(srv.Close)
	return srv
}

// assertReplaysFullBody calls GetBody twice and checks that each call gives a fresh reader with
// the whole body that was sent.
func assertReplaysFullBody(t *testing.T, req *http.Request, want string) {
	t.Helper()
	if req == nil {
		t.Fatal("no request was sent")
	}
	if req.GetBody == nil {
		t.Fatal("GetBody is nil, so the transport cannot replay the body")
	}
	for i := 0; i < 2; i++ {
		rc, err := req.GetBody()
		if err != nil {
			t.Fatalf("GetBody call %d: %v", i+1, err)
		}
		got, err := io.ReadAll(rc)
		_ = rc.Close()
		if err != nil {
			t.Fatalf("read replayed body %d: %v", i+1, err)
		}
		if string(got) != want {
			t.Fatalf("replayed body %d = %q, want %q", i+1, got, want)
		}
	}
}

func TestExchangeSetsGetBodyForJSONRequest(t *testing.T) {
	// Arrange
	var received string
	srv := bodyRecordingServer(t, &received)
	transport := &capturingTransport{}
	c := NewUnsigned(srv.URL, "", &http.Client{Transport: transport}, nil)

	// Act
	_, err := c.Put("/api/things/1", map[string]string{"name": "replayed"})

	// Assert
	if err != nil {
		t.Fatalf("Put: %v", err)
	}
	if !strings.Contains(received, `"replayed"`) {
		t.Fatalf("server received %q", received)
	}
	assertReplaysFullBody(t, transport.last, received)
}

func TestUploadDocumentFileSetsGetBodyThatReopensTheFile(t *testing.T) {
	// Arrange
	var received string
	srv := bodyRecordingServer(t, &received)
	transport := &capturingTransport{}
	c := NewUnsigned(srv.URL, "", &http.Client{Transport: transport}, nil)
	path := filepath.Join(t.TempDir(), "report.txt")
	if err := os.WriteFile(path, []byte("file contents to replay"), 0o600); err != nil {
		t.Fatalf("write file: %v", err)
	}

	// Act
	_, err := c.UploadDocumentFile(path, nil, "")

	// Assert
	if err != nil {
		t.Fatalf("UploadDocumentFile: %v", err)
	}
	if !strings.Contains(received, "file contents to replay") {
		t.Fatalf("server received %q", received)
	}
	assertReplaysFullBody(t, transport.last, received)
}
