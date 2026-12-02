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

func TestCutKeepsTheAPILimit(t *testing.T) {
	if got := cut("short", 10); got != "short" {
		t.Errorf("cut a text within the limit: %q", got)
	}
	// Each emoji is two UTF-16 code units; the cut never splits one.
	if got := cut(strings.Repeat("😀", 6), 10); got != strings.Repeat("😀", 4)+"…" || length(got) > 10 {
		t.Errorf("got %q (%d units)", got, length(got))
	}
}
