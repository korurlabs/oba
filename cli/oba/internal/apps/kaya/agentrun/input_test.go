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

// TestReadTextCountsUTF16Units checks that ReadText takes a text at the limit and refuses one a unit
// over it, counting UTF-16 code units as the API does, so an emoji counts twice.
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

// TestReadTextRefusesBlankAndBinary checks that ReadText refuses a file of only white space and a
// file that is not valid UTF-8.
func TestReadTextRefusesBlankAndBinary(t *testing.T) {
	for name, content := range map[string]string{"blank": " \n\t\n", "binary": "plan\xff\xfe"} {
		t.Run(name, func(t *testing.T) {
			if _, err := ReadText("--file", writeFile(t, content), 100); err == nil {
				t.Fatal("want a refusal")
			}
		})
	}
}

// TestReadScopeTrimsAndSkipsBlankLines checks that ReadScope trims each path, CRLF endings
// included, and skips blank lines.
func TestReadScopeTrimsAndSkipsBlankLines(t *testing.T) {
	got, err := ReadScope(writeFile(t, "  cli/oba/main.go \r\n\n\tbackend/pom.xml\n\n"))
	if err != nil {
		t.Fatal(err)
	}
	if want := []string{"cli/oba/main.go", "backend/pom.xml"}; !reflect.DeepEqual(got, want) {
		t.Fatalf("got %q, want %q", got, want)
	}
}

// TestReadScopeOfBlankLinesIsEmpty checks that a file of blank lines, or an empty file, gives an
// empty scope that is not nil, so that the plan request sends [] rather than null.
func TestReadScopeOfBlankLinesIsEmpty(t *testing.T) {
	for name, content := range map[string]string{"blank lines": "\n \r\n\t\n", "empty file": ""} {
		t.Run(name, func(t *testing.T) {
			got, err := ReadScope(writeFile(t, content))
			if err != nil {
				t.Fatal(err)
			}
			if got == nil || len(got) != 0 {
				t.Fatalf("got %#v, want an empty, non-nil scope", got)
			}
		})
	}
}

// TestReadScopeRefusesWhatTheAPIRefuses checks that ReadScope refuses a scope with more paths than
// the API takes, or with a path longer than the API takes, before anything is sent.
func TestReadScopeRefusesWhatTheAPIRefuses(t *testing.T) {
	cases := map[string]struct {
		content string
		want    string
	}{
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

// TestCutKeepsTheAPILimit checks that cut leaves a text within the limit as it is and shortens a
// longer one to the limit with an ellipsis, without splitting an emoji's two UTF-16 code units.
func TestCutKeepsTheAPILimit(t *testing.T) {
	if got := cut("short", 10); got != "short" {
		t.Errorf("cut a text within the limit: %q", got)
	}
	// Each emoji is two UTF-16 code units; the cut never splits one.
	if got := cut(strings.Repeat("😀", 6), 10); got != strings.Repeat("😀", 4)+"…" || length(got) > 10 {
		t.Errorf("got %q (%d units)", got, length(got))
	}
}
