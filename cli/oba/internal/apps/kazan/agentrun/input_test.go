package agentrun

import (
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
)

func writeFile(t *testing.T, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), "input.txt")
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

func TestReadTextCountsUTF16Units(t *testing.T) {
	// An emoji is one rune but two UTF-16 code units, as the API counts it.
	atLimit := strings.Repeat("😀", 5)
	if _, err := ReadText("--file", writeFile(t, atLimit), 10); err != nil {
		t.Fatalf("text at the limit refused: %v", err)
	}
	_, err := ReadText("--file", writeFile(t, atLimit+"a"), 10)
	if err == nil || !strings.Contains(err.Error(), "has 11 UTF-16 code units; the API takes at most 10") {
		t.Fatalf("got %v, want the oversize refusal", err)
	}
}

func TestReadTextRefusesBlankAndBinary(t *testing.T) {
	for name, content := range map[string]string{"blank": " \n\t\n", "binary": "plan\xff\xfe"} {
		t.Run(name, func(t *testing.T) {
			if _, err := ReadText("--file", writeFile(t, content), 100); err == nil {
				t.Fatal("want a refusal")
			}
		})
	}
}

func TestReadScopeTrimsAndSkipsBlankLines(t *testing.T) {
	got, err := ReadScope(writeFile(t, "  cli/oba/main.go \r\n\n\tbackend/pom.xml\n\n"))
	if err != nil {
		t.Fatal(err)
	}
	if want := []string{"cli/oba/main.go", "backend/pom.xml"}; !reflect.DeepEqual(got, want) {
		t.Fatalf("got %q, want %q", got, want)
	}
}

func TestReadScopeRefusesWhatTheAPIRefuses(t *testing.T) {
	cases := map[string]struct {
		content string
		want    string
	}{
		"no path":       {"\n \n", "names no path"},
		"too many":      {strings.Repeat("a.go\n", MaxScopeEntries+1), "names 201 paths; the API takes at most 200"},
		"path too long": {strings.Repeat("a", MaxScopeEntryLength+1) + "\n", "has 501 UTF-16 code units; the API takes at most 500"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			_, err := ReadScope(writeFile(t, tc.content))
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("got %v, want %q", err, tc.want)
			}
		})
	}
}

func TestCheckTransportAllowsOnlyHTTPSOrLoopback(t *testing.T) {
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
		if err := checkTransport(url); (err == nil) != ok {
			t.Errorf("checkTransport(%q) = %v, want allowed %v", url, err, ok)
		}
	}
}

func TestCheckPublishRefusesUnknownNameAndShortCommit(t *testing.T) {
	commit := strings.Repeat("a", 40)
	if err := CheckPublish("agent-run-fix", commit); err != nil {
		t.Fatalf("valid publish refused: %v", err)
	}
	if err := CheckPublish("agent-run-deploy", commit); err == nil {
		t.Error("unknown workflow name accepted")
	}
	if err := CheckPublish("agent-run-fix", "abc123"); err == nil {
		t.Error("short commit accepted")
	}
	if err := CheckPublish("agent-run-fix", strings.Repeat("A", 40)); err == nil {
		t.Error("upper-case commit accepted")
	}
}
