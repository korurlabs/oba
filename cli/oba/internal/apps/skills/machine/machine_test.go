package machine

import (
	"bytes"
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/internal/cloudmarker"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

const laptopToken = "kyt_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

// laptop makes the test run as on a developer's machine: CLAUDE_CODE_REMOTE unset and no cloud
// marker, whatever the machine running the tests has.
func laptop(t *testing.T) {
	t.Helper()
	t.Setenv(EnvRemote, "")
	useMarker(t, filepath.Join(t.TempDir(), "absent"))
}

// useMarker points the cloud marker at path for the test.
func useMarker(t *testing.T, path string) {
	t.Helper()
	t.Cleanup(cloudmarker.Move(path))
}

// writeMarker writes a cloud marker with content and points the test at it.
func writeMarker(t *testing.T, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), "cloud")
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	useMarker(t, path)
	return path
}

// captureWarnings collects the warnings of the test and lets it warn afresh.
func captureWarnings(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	previous := warnings
	warnings = &buf
	ignoredTokenWarned.Store(false)
	t.Cleanup(func() {
		warnings = previous
		ignoredTokenWarned.Store(false)
	})
	return &buf
}

// fakeKagi puts a kagi on PATH that prints laptopToken and leaves a file behind when it runs, and
// returns that file's path.
func fakeKagi(t *testing.T) string {
	t.Helper()
	dir := t.TempDir()
	script := "#!/bin/sh\n: > \"$0.ran\"\nprintf %s " + laptopToken + "\n"
	if err := os.WriteFile(filepath.Join(dir, "kagi"), []byte(script), 0o700); err != nil { // #nosec G306 -- an executable test double
		t.Fatal(err)
	}
	t.Setenv("PATH", dir)
	return filepath.Join(dir, "kagi.ran")
}

func ran(t *testing.T, path string) bool {
	t.Helper()
	_, err := os.Stat(path)
	if err != nil && !errors.Is(err, os.ErrNotExist) {
		t.Fatal(err)
	}
	return err == nil
}

// authServer is an https Skills that the default transport trusts for the test, and that records the
// Authorization header of every request.
type authServer struct {
	*httptest.Server
	mu      sync.Mutex
	headers []string
}

func newAuthServer(t *testing.T) *authServer {
	t.Helper()
	s := &authServer{}
	s.Server = httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		s.mu.Lock()
		s.headers = append(s.headers, r.Header.Get("Authorization"))
		s.mu.Unlock()
		_, _ = w.Write([]byte(`{"success":true,"data":{"organizationId":"org","repositories":[]}}`))
	}))
	t.Cleanup(s.Close)
	previous := http.DefaultTransport
	http.DefaultTransport = s.Client().Transport
	t.Cleanup(func() { http.DefaultTransport = previous })
	return s
}

func (s *authServer) host(t *testing.T) string {
	t.Helper()
	parsed, err := url.Parse(s.URL)
	if err != nil {
		t.Fatal(err)
	}
	return parsed.Host
}

func (s *authServer) seen() []string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return append([]string(nil), s.headers...)
}

func TestAPIURL_isTheEnvironmentElseProductionAndNeverTheSession(t *testing.T) {
	laptop(t)
	clitest.SetupHome(t)
	clitest.LoginTo(t, "http://localhost:8080", clitest.OrgIDAcme)
	if got := APIURL(); got != config.ProdAPIURL {
		t.Fatalf("APIURL() = %q with a stored session, want %q", got, config.ProdAPIURL)
	}
	t.Setenv(config.EnvAPIURL, "http://localhost:8080/")
	if got := APIURL(); got != "http://localhost:8080" {
		t.Fatalf("APIURL() = %q, want the environment without the slash", got)
	}
}

func TestToken_takesTheEnvironmentFirst(t *testing.T) {
	laptop(t)
	t.Setenv(EnvToken, "  kyt_test  ")
	if token, err := Token(context.Background()); err != nil || token != "kyt_test" {
		t.Fatalf("Token() = %q, %v", token, err)
	}
}

func TestToken_namesTheVariableWithoutKagi(t *testing.T) {
	laptop(t)
	t.Setenv(EnvToken, "")
	t.Setenv("PATH", t.TempDir())
	if _, err := Token(context.Background()); err == nil || !strings.Contains(err.Error(), EnvToken) {
		t.Fatalf("err = %v, want one that names %s", err, EnvToken)
	}
}

func TestToken_saysWhyKagiFailed(t *testing.T) {
	cases := map[string]struct {
		script    string
		want      string
		signedOut bool
	}{
		"signed out": {
			script:    `echo "Error: you are not logged in. Run 'kagi login' to authenticate" >&2; exit 1`,
			want:      "you are not signed in to Kagi, so oba cannot read your Skills machine token; run `kagi login` to sign in",
			signedOut: true,
		},
		"another reason, on one line": {
			script: `printf 'Error: access denied\nto /skills/recorder\n' >&2; exit 1`,
			want:   "kagi could not read SKILLS_RECORDER_TOKEN: access denied to /skills/recorder (exit status 1)",
		},
		"escape sequences and control characters are removed": {
			script: `printf '\033[31mError: \033[0maccess\000 denied\n' >&2; exit 1`,
			want:   "kagi could not read SKILLS_RECORDER_TOKEN: access denied (exit status 1)",
		},
		"a long reason is cut": {
			script: "echo '" + strings.Repeat("é", maxKagiReason+1) + "' >&2; exit 1",
			want:   "kagi could not read SKILLS_RECORDER_TOKEN: " + strings.Repeat("é", maxKagiReason) + "... (exit status 1)",
		},
		"no reason": {
			script: "exit 3",
			want:   "kagi could not read SKILLS_RECORDER_TOKEN and gave no reason: exit status 3",
		},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			laptop(t)
			t.Setenv(EnvToken, "")
			dir := t.TempDir()
			if err := os.WriteFile(filepath.Join(dir, "kagi"), []byte("#!/bin/sh\n"+tc.script+"\n"), 0o700); err != nil { // #nosec G306 -- an executable test double
				t.Fatal(err)
			}
			t.Setenv("PATH", dir)
			token, err := Token(context.Background())
			if token != "" || err == nil || err.Error() != tc.want {
				t.Fatalf("Token() = %q, %v; want the error %q", token, err, tc.want)
			}
			if errors.Is(err, ErrKagiSignedOut) != tc.signedOut {
				t.Fatalf("errors.Is(%v, ErrKagiSignedOut) = %v, want %v", err, !tc.signedOut, tc.signedOut)
			}
		})
	}
}

func TestCheckTransport_allowsPlainHTTPOnlyToThisMachine(t *testing.T) {
	laptop(t)
	if CheckTransport("http://api.korur.com") == nil || CheckTransport("http://127.0.0.1:8080") != nil ||
		CheckTransport("http://localhost:8080") != nil || CheckTransport("https://api.korur.com") != nil {
		t.Fatal("plain http is allowed only to a loopback API")
	}
}

func TestCloud_isOnWithTheVariableOrTheMarker(t *testing.T) {
	for _, tc := range []struct {
		remote string
		marker bool
		want   bool
	}{
		{"", false, false},
		{"false", false, false},
		{"1", false, false},
		{"true", false, true},
		{" TRUE ", false, true},
		{"", true, true},
		{"false", true, true},
		{"true", true, true},
	} {
		name := "remote=" + tc.remote + ",marker=" + map[bool]string{true: "yes", false: "no"}[tc.marker]
		t.Run(name, func(t *testing.T) {
			t.Setenv(EnvRemote, tc.remote)
			if tc.marker {
				writeMarker(t, "0.7.0\n")
			} else {
				useMarker(t, filepath.Join(t.TempDir(), "absent"))
			}
			if got := Cloud(); got != tc.want {
				t.Fatalf("Cloud() = %v, want %v", got, tc.want)
			}
		})
	}
}

func TestCloud_aMarkerThatCannotBeCheckedCountsAsPresent(t *testing.T) {
	t.Setenv(EnvRemote, "")
	dir := t.TempDir()
	file := filepath.Join(dir, "file")
	if err := os.WriteFile(file, nil, 0o600); err != nil {
		t.Fatal(err)
	}
	dangling := filepath.Join(dir, "dangling")
	if err := os.Symlink(filepath.Join(dir, "gone"), dangling); err != nil {
		t.Fatal(err)
	}
	for name, path := range map[string]string{"below a file": filepath.Join(file, "cloud"), "dangling link": dangling, "directory": dir} {
		t.Run(name, func(t *testing.T) {
			useMarker(t, path)
			if !Cloud() {
				t.Fatal("Cloud() = false, want the run treated as a cloud run")
			}
			if got := APIURL(); got != "" {
				t.Errorf("APIURL() = %q, want none", got)
			}
			if err := CheckTransport(config.ProdAPIURL); err == nil || !strings.Contains(err.Error(), "cloud marker") {
				t.Errorf("CheckTransport = %v, want an error about the cloud marker", err)
			}
		})
	}
}

func TestToken_aCloudRunReadsNeitherTheVariableNorKagi(t *testing.T) {
	captureWarnings(t)
	t.Setenv(EnvToken, "")
	kagiRan := fakeKagi(t)

	laptop(t)
	if token, err := Token(context.Background()); err != nil || token != laptopToken || !ran(t, kagiRan) {
		t.Fatalf("laptop Token() = %q, %v, kagi ran %v; want the token from kagi", token, err, ran(t, kagiRan))
	}
	if err := os.Remove(kagiRan); err != nil {
		t.Fatal(err)
	}

	for name, setup := range map[string]func(t *testing.T){
		"variable": func(t *testing.T) { t.Setenv(EnvRemote, "true") },
		"marker":   func(t *testing.T) { writeMarker(t, "0.7.0\n") },
	} {
		t.Run(name, func(t *testing.T) {
			setup(t)
			token, err := Token(context.Background())
			if err != nil || token != ProxyCredential {
				t.Fatalf("Token() = %q, %v; want the proxy credential", token, err)
			}
			if ran(t, kagiRan) {
				t.Fatal("kagi ran in a cloud run")
			}
		})
	}
}

func TestToken_aCloudRunIgnoresTheVariableWithOneWarning(t *testing.T) {
	laptop(t)
	t.Setenv(EnvRemote, "true")
	t.Setenv(EnvToken, laptopToken)
	warned := captureWarnings(t)
	for range 3 {
		if token, err := Token(context.Background()); err != nil || token != ProxyCredential {
			t.Fatalf("Token() = %q, %v; want the proxy credential", token, err)
		}
	}
	lines := strings.Split(strings.TrimSpace(warned.String()), "\n")
	if len(lines) != 1 || !strings.Contains(lines[0], EnvToken+" is ignored in a cloud run") {
		t.Fatalf("warnings = %q, want one line about %s", warned.String(), EnvToken)
	}
	if strings.Contains(warned.String(), laptopToken) {
		t.Fatal("the warning holds the token")
	}
}

func TestToken_aCloudRunWithoutTheVariableDoesNotWarn(t *testing.T) {
	laptop(t)
	t.Setenv(EnvRemote, "true")
	t.Setenv(EnvToken, "")
	warned := captureWarnings(t)
	if _, err := Token(context.Background()); err != nil || warned.Len() != 0 {
		t.Fatalf("Token() err %v, warnings %q", err, warned.String())
	}
}

func TestClient_aCloudRunSendsNoAuthorizationHeaderToTheMarkerHost(t *testing.T) {
	captureWarnings(t)
	skills := newAuthServer(t)
	t.Setenv(EnvRemote, "")
	t.Setenv(EnvToken, laptopToken)
	t.Setenv(config.EnvAPIURL, "http://localhost:1")
	kagiRan := fakeKagi(t)
	writeMarker(t, "0.7.0\n"+markerHostKey+"="+skills.host(t)+"\n")

	if got := APIURL(); got != skills.URL {
		t.Fatalf("APIURL() = %q, want the marker host %s", got, skills.URL)
	}
	api, err := Client(context.Background(), time.Second)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := api.DeliveryRepositories(context.Background()); err != nil {
		t.Fatal(err)
	}
	if got := skills.seen(); len(got) != 1 || got[0] != "" {
		t.Fatalf("Skills saw Authorization %q, want one request without it", got)
	}
	if ran(t, kagiRan) {
		t.Fatal("kagi ran in a cloud run")
	}
}

func TestClient_aLaptopStillSendsTheMachineToken(t *testing.T) {
	laptop(t)
	skills := newAuthServer(t)
	t.Setenv(EnvToken, laptopToken)
	t.Setenv(config.EnvAPIURL, skills.URL)
	api, err := Client(context.Background(), time.Second)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := api.DeliveryRepositories(context.Background()); err != nil {
		t.Fatal(err)
	}
	if got := skills.seen(); len(got) != 1 || got[0] != "Bearer "+laptopToken {
		t.Fatalf("Skills saw Authorization %q, want the machine token", got)
	}
}

func TestAPIURL_aCloudRunTakesTheHostFromTheMarker(t *testing.T) {
	t.Setenv(EnvRemote, "")
	t.Setenv(config.EnvAPIURL, "https://other.example.com")
	writeMarker(t, "0.7.0\r\nskills_host = skills.example.com:8443\r\n")
	if got := APIURL(); got != "https://skills.example.com:8443" {
		t.Fatalf("APIURL() = %q, want the marker host over https", got)
	}
	if err := CheckTransport("https://skills.example.com:8443"); err != nil {
		t.Fatalf("CheckTransport of the marker host = %v", err)
	}
	for _, other := range []string{config.ProdAPIURL, "https://other.example.com", ""} {
		if err := CheckTransport(other); err == nil {
			t.Errorf("CheckTransport(%q) = nil, want a refusal of a host the marker did not choose", other)
		}
	}
}

func TestAPIURL_aCloudRunWithoutAMarkerHostKeepsTheDefault(t *testing.T) {
	for name, setup := range map[string]func(t *testing.T){
		"version only": func(t *testing.T) { t.Setenv(EnvRemote, ""); writeMarker(t, "0.7.0\n") },
		"empty marker": func(t *testing.T) { t.Setenv(EnvRemote, ""); writeMarker(t, "") },
		"no marker":    func(t *testing.T) { laptop(t); t.Setenv(EnvRemote, "true") },
	} {
		t.Run(name, func(t *testing.T) {
			setup(t)
			t.Setenv(config.EnvAPIURL, "")
			if got := APIURL(); got != config.ProdAPIURL {
				t.Fatalf("APIURL() = %q, want %q", got, config.ProdAPIURL)
			}
			if err := CheckTransport(config.ProdAPIURL); err != nil {
				t.Fatalf("CheckTransport = %v", err)
			}
			t.Setenv(config.EnvAPIURL, "http://localhost:8080")
			if got := APIURL(); got != "http://localhost:8080" {
				t.Fatalf("APIURL() = %q, want the API chosen as on a laptop", got)
			}
		})
	}
}

func TestAPIURL_aMalformedMarkerIsAnErrorAndNoHost(t *testing.T) {
	t.Setenv(EnvRemote, "true")
	t.Setenv(config.EnvAPIURL, "")
	captureWarnings(t)
	for name, content := range map[string]string{
		"unknown setting":     "0.7.0\nskills-host=skills.example.com\n",
		"host twice":          "0.7.0\nskills_host=a.example.com\nskills_host=b.example.com\n",
		"empty host":          "0.7.0\nskills_host=\n",
		"scheme":              "0.7.0\nskills_host=https://skills.example.com\n",
		"path":                "0.7.0\nskills_host=skills.example.com/skills\n",
		"user":                "0.7.0\nskills_host=user@skills.example.com\n",
		"space in the host":   "0.7.0\nskills_host=skills example.com\n",
		"second bare line":    "0.7.0\nskills.example.com\n",
		"larger than allowed": "0.7.0\n" + strings.Repeat("#", maxMarkerBytes),
	} {
		t.Run(name, func(t *testing.T) {
			path := writeMarker(t, content)
			if got := APIURL(); got != "" {
				t.Fatalf("APIURL() = %q, want none for a malformed marker", got)
			}
			for _, apiURL := range []string{"", config.ProdAPIURL} {
				err := CheckTransport(apiURL)
				if err == nil || !strings.Contains(err.Error(), path) {
					t.Fatalf("CheckTransport(%q) = %v, want an error that names %s", apiURL, err, path)
				}
			}
			if _, err := Client(context.Background(), time.Second); err == nil {
				t.Fatal("Client() built a client for a malformed marker")
			}
		})
	}
}

func TestProxyCredential_isNoValueAnEnvironmentVariableCanHold(t *testing.T) {
	if !strings.ContainsRune(ProxyCredential, 0) {
		t.Fatal("the proxy credential must hold a NUL byte, which no environment variable can carry")
	}
	if err := os.Setenv("SKILLS_TEST_PROXY_CREDENTIAL", ProxyCredential); err == nil {
		_ = os.Unsetenv("SKILLS_TEST_PROXY_CREDENTIAL")
		t.Fatal("an environment variable took the proxy credential")
	}
}

// TestMarkPolicyLoaded_leavesARegularFileOnceAndPolicyLoadedTakesOnlyThat checks the policy
// sentinel: absent, it is not loaded; MarkPolicyLoaded leaves a regular file that PolicyLoaded takes,
// and a second call keeps it. A link placed at the path is neither followed nor taken as proof, a
// folder is no proof either, and a path that cannot be read is an error.
func TestMarkPolicyLoaded_leavesARegularFileOnceAndPolicyLoadedTakesOnlyThat(t *testing.T) {
	dir := t.TempDir()
	useSentinel := func(t *testing.T, path string) { t.Cleanup(cloudmarker.MoveSentinel(path)) }

	t.Run("left by the hook", func(t *testing.T) {
		useSentinel(t, filepath.Join(dir, "left"))
		if loaded, err := PolicyLoaded(); loaded || err != nil {
			t.Fatalf("before: PolicyLoaded() = %v, %v; want false, nil", loaded, err)
		}
		for range 2 {
			if err := MarkPolicyLoaded(); err != nil {
				t.Fatal(err)
			}
		}
		if loaded, err := PolicyLoaded(); !loaded || err != nil {
			t.Fatalf("after: PolicyLoaded() = %v, %v; want true, nil", loaded, err)
		}
	})
	t.Run("a link at the path", func(t *testing.T) {
		target := filepath.Join(dir, "target")
		if err := os.WriteFile(target, []byte("kept\n"), 0o600); err != nil {
			t.Fatal(err)
		}
		link := filepath.Join(dir, "link")
		if err := os.Symlink(target, link); err != nil {
			t.Fatal(err)
		}
		useSentinel(t, link)
		if err := MarkPolicyLoaded(); err != nil {
			t.Fatal(err)
		}
		if content, err := os.ReadFile(target); err != nil || string(content) != "kept\n" {
			t.Fatalf("the link's target holds %q, %v; want it untouched", content, err)
		}
		if loaded, err := PolicyLoaded(); loaded || err != nil {
			t.Fatalf("PolicyLoaded() = %v, %v; want false, nil", loaded, err)
		}
	})
	t.Run("a folder at the path", func(t *testing.T) {
		useSentinel(t, t.TempDir())
		if loaded, err := PolicyLoaded(); loaded || err != nil {
			t.Fatalf("PolicyLoaded() = %v, %v; want false, nil", loaded, err)
		}
	})
	t.Run("a path below a file", func(t *testing.T) {
		file := filepath.Join(dir, "file")
		if err := os.WriteFile(file, nil, 0o600); err != nil {
			t.Fatal(err)
		}
		useSentinel(t, filepath.Join(file, "sentinel"))
		if loaded, err := PolicyLoaded(); loaded || err == nil {
			t.Fatalf("PolicyLoaded() = %v, %v; want false and an error", loaded, err)
		}
		if err := MarkPolicyLoaded(); err == nil {
			t.Fatal("MarkPolicyLoaded() = nil, want an error")
		}
	})
}
