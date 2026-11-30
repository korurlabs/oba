// Package machine is how the Kaya commands that run without a user, inside Claude Code sessions
// and in the background, reach Kaya: the API URL and the machine token (kyt_...), which the
// recorder, config delivery, plan feedback, lessons and proposals send instead of a user's
// sign-in.
//
// A cloud run, a Claude Code session on the web, holds no machine token. The egress proxy of its
// cloud environment adds the environment's network secret to each request to the Kaya host, so
// the Kaya calls of a cloud run carry no Authorization header, and the Kaya host comes from the
// cloud marker that the environment's setup script writes.
package machine

import (
	"context"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"net"
	"net/url"
	"os"
	"os/exec"
	"regexp"
	"strings"
	"sync/atomic"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/client"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

const (
	// EnvToken holds the machine token.
	EnvToken = "KAYA_RECORDER_TOKEN"
	// kagiPath is the Kagi app whose personal environment holds the machine token.
	kagiPath = "/kaya/recorder"

	// EnvRemote is true in a Claude Code session on the web.
	EnvRemote = "CLAUDE_CODE_REMOTE"
	// ProxyCredential is what Token returns in a cloud run. It is no token: NewClient builds a
	// client that sends no Authorization header for it, and the egress proxy adds the network
	// secret. Its NUL byte cannot occur in an environment variable or in the output of kagi, so no
	// laptop token is ever taken for it, and net/http refuses it as a header value.
	ProxyCredential = "\x00proxy"
	// markerHostKey is the setting of the cloud marker that names the Kaya host.
	markerHostKey = "kaya_host"
	// maxMarkerBytes bounds the read of the cloud marker, which holds two short lines.
	maxMarkerBytes = 4 << 10
)

// cloudMarker is the file the setup script of a cloud environment writes as its last step, after
// oba, the git hooks and the settings are in place. It holds the oba version on its first line
// and, when the Kaya calls go to a host other than the default one, a line kaya_host=<host>. Its
// presence alone turns cloud mode on, so a session that changes CLAUDE_CODE_REMOTE cannot turn it
// off. Tests point it elsewhere.
var cloudMarker = "/etc/oba-kaya/cloud"

// hostPattern is a host name or an IPv4 address, with an optional port: no scheme, path or user.
var hostPattern = regexp.MustCompile(`^[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?(?::[0-9]{1,5})?$`)

var (
	// warnings receives the warnings of a cloud run. Hooks show stderr to Claude Code, and a
	// detached sender points it at its log.
	warnings io.Writer = os.Stderr
	// ignoredTokenWarned keeps the warning about an ignored KAYA_RECORDER_TOKEN to one per process.
	ignoredTokenWarned atomic.Bool
)

// Cloud reports whether this is a cloud run: CLAUDE_CODE_REMOTE is true or the cloud marker is
// present. A marker whose presence cannot be checked counts as present, so an unreadable marker
// is reported as an error instead of the laptop token being read.
func Cloud() bool {
	if strings.EqualFold(strings.TrimSpace(os.Getenv(EnvRemote)), "true") {
		return true
	}
	_, err := os.Lstat(cloudMarker)
	return !errors.Is(err, fs.ErrNotExist)
}

// APIURL is the API the machine calls go to: OBA_API_URL, else production. It reads no stored
// session, because the hooks call it on every tool use and must neither wait on nor prompt for
// the keyring; a developer on the local stack sets OBA_API_URL. In a cloud run the host the cloud
// marker names comes first. APIURL is empty when the marker cannot be read or names no valid
// host; CheckTransport then says why, and nothing is sent.
func APIURL() string {
	apiURL, err := resolveAPIURL()
	if err != nil {
		// rule-10-no-op -- reason: an empty URL sends nothing, and CheckTransport, which every machine call passes first, reports this error.
		return ""
	}
	return apiURL
}

// resolveAPIURL is APIURL with the reason a cloud marker cannot be used.
func resolveAPIURL() (string, error) {
	apiURL := config.Resolve(config.Endpoints{}).APIURL
	if !Cloud() {
		return apiURL, nil
	}
	host, err := markerHost()
	if err != nil {
		return "", err
	}
	if host == "" {
		return apiURL, nil
	}
	return "https://" + host, nil
}

// markerHost is the Kaya host the cloud marker names, empty when the marker names none or is
// absent; an absent marker leaves the host to the default, as on a laptop.
func markerHost() (string, error) {
	if _, err := os.Lstat(cloudMarker); errors.Is(err, fs.ErrNotExist) {
		return "", nil
	}
	file, err := os.Open(cloudMarker)
	if err != nil {
		return "", fmt.Errorf("read the cloud marker: %w", err)
	}
	defer func() { _ = file.Close() }()
	data, err := io.ReadAll(io.LimitReader(file, maxMarkerBytes+1))
	if err != nil {
		return "", fmt.Errorf("read the cloud marker %s: %w", cloudMarker, err)
	}
	if len(data) > maxMarkerBytes {
		return "", fmt.Errorf("the cloud marker %s is larger than %d bytes", cloudMarker, maxMarkerBytes)
	}
	host, err := parseMarker(string(data))
	if err != nil {
		return "", fmt.Errorf("the cloud marker %s is malformed: %w; it holds the oba version and optionally a line %s=<host>", cloudMarker, err, markerHostKey)
	}
	return host, nil
}

// parseMarker reads the content of the cloud marker: the oba version as its first line, which oba
// does not use, and at most one line kaya_host=<host>. Anything else is an error, so that a typo
// never sends a cloud run's sessions to the default host instead of the one meant.
func parseMarker(text string) (string, error) {
	host := ""
	seen := 0
	for _, line := range strings.Split(text, "\n") {
		line = strings.TrimSpace(line)
		if line == "" {
			continue
		}
		seen++
		key, value, ok := strings.Cut(line, "=")
		if !ok {
			if seen > 1 {
				return "", fmt.Errorf("the line %q is not %s=<host>", line, markerHostKey)
			}
			continue
		}
		key, value = strings.TrimSpace(key), strings.TrimSpace(value)
		switch {
		case key != markerHostKey:
			return "", fmt.Errorf("unknown setting %q", key)
		case host != "":
			return "", fmt.Errorf("%s is set twice", markerHostKey)
		case !hostPattern.MatchString(value):
			return "", fmt.Errorf("%s=%q is not a host name with an optional port", markerHostKey, value)
		}
		host = value
	}
	return host, nil
}

// Token is the machine token: KAYA_RECORDER_TOKEN, else from the developer's Kagi personal
// environment. In a cloud run it is ProxyCredential: it reads neither, and warns once when
// KAYA_RECORDER_TOKEN is set, because an environment variable of a cloud environment can be read
// by everyone who uses the environment.
func Token(ctx context.Context) (string, error) {
	if Cloud() {
		warnIgnoredToken()
		return ProxyCredential, nil
	}
	if token := strings.TrimSpace(os.Getenv(EnvToken)); token != "" {
		return token, nil
	}
	kagi, err := exec.LookPath("kagi")
	if err != nil {
		return "", fmt.Errorf("no %s and no kagi on PATH", EnvToken)
	}
	cmd := exec.CommandContext(ctx, kagi, "run", "--personal", "--path", kagiPath, "--", // #nosec G204 -- fixed kagi arguments
		"sh", "-c", `printf %s "$`+EnvToken+`"`)
	out, err := cmd.Output()
	if err != nil {
		return "", fmt.Errorf("read %s through kagi: %w", EnvToken, err)
	}
	token := strings.TrimSpace(string(out))
	if token == "" {
		return "", fmt.Errorf("no %s in your Kagi personal environment (kagi secrets set --personal --path %s --from-file /dev/stdin, then enter %s=<token> and Ctrl-D)", EnvToken, kagiPath, EnvToken)
	}
	return token, nil
}

// warnIgnoredToken tells a cloud run once that its KAYA_RECORDER_TOKEN is not used. Only whether
// the variable is set is read, never its value.
func warnIgnoredToken() {
	if os.Getenv(EnvToken) == "" || !ignoredTokenWarned.CompareAndSwap(false, true) {
		return
	}
	_, _ = fmt.Fprintf(warnings, "oba kaya: %s is ignored in a cloud run: the proxy of the cloud environment adds the Kaya credential "+
		"as a network secret; remove the variable from the environment\n", EnvToken)
}

// NewClient returns a client of apiURL that sends token, or, for ProxyCredential, one that sends
// no Authorization header.
func NewClient(apiURL, token string) *client.Client {
	if token == ProxyCredential {
		return client.NewProxied(apiURL)
	}
	return client.New(apiURL, "", func(context.Context) (string, error) { return token, nil })
}

// Client returns a client of the API that sends the machine token, read once within
// tokenTimeout, since each read can go through kagi. The API must be reached over https or on a
// loopback address. In a cloud run the client sends no token (see NewClient).
func Client(ctx context.Context, tokenTimeout time.Duration) (*client.Client, error) {
	apiURL := APIURL()
	if err := CheckTransport(apiURL); err != nil {
		return nil, err
	}
	tokenCtx, cancel := context.WithTimeout(ctx, tokenTimeout)
	defer cancel()
	token, err := Token(tokenCtx)
	if err != nil {
		return nil, err
	}
	return NewClient(apiURL, token), nil
}

// IsLoopback reports whether the API URL names this machine.
func IsLoopback(apiURL string) bool {
	parsed, err := url.Parse(apiURL)
	if err != nil {
		return false
	}
	host := parsed.Hostname()
	if host == "localhost" {
		return true
	}
	ip := net.ParseIP(host)
	return ip != nil && ip.IsLoopback()
}

// CheckTransport refuses to send the machine token over plain http to another machine. In a cloud
// run it also refuses any API other than the one APIURL chose, and reports a cloud marker that
// cannot be used, so the sessions of a cloud run reach no host the marker did not choose.
func CheckTransport(apiURL string) error {
	if Cloud() {
		want, err := resolveAPIURL()
		if err != nil {
			return err
		}
		if apiURL != want {
			return fmt.Errorf("in this cloud run the Kaya API is %s, not %s", want, apiURL)
		}
	}
	parsed, err := url.Parse(apiURL)
	if err != nil {
		return fmt.Errorf("the API URL %q is invalid: %w", apiURL, err)
	}
	if parsed.Scheme == "https" || (parsed.Scheme == "http" && IsLoopback(apiURL)) {
		return nil
	}
	return fmt.Errorf("the API URL %s is not https; the machine token is sent only over https or to this machine", apiURL)
}
