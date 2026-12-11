package documentfolder

import (
	"strings"
	"testing"
)

func TestParseTarget(t *testing.T) {
	const id = "f0000000-0000-4000-8000-000000000001"
	for _, arg := range []string{"root", " ROOT ", "Root"} {
		if got, err := ParseTarget("--parent", arg); err != nil || got != nil {
			t.Errorf("%q: got %v, err %v, want the root", arg, got, err)
		}
	}
	if got, err := ParseTarget("--parent", " "+id+" "); err != nil || got == nil || *got != id {
		t.Errorf("id: got %v, err %v", got, err)
	}
	for arg, wantErr := range map[string]string{
		"":      "--folder is required: a folder ID or root",
		"  ":    "--folder is required: a folder ID or root",
		"Legal": `--folder: invalid document folder ID "Legal"`,
		"roots": `--folder: invalid document folder ID "roots"`,
	} {
		if _, err := ParseTarget("--folder", arg); err == nil || !strings.Contains(err.Error(), wantErr) {
			t.Errorf("%q: err = %v, want %q", arg, err, wantErr)
		}
	}
}

func TestPlace(t *testing.T) {
	id := "f1"
	if got := Place(nil); got != "the root" {
		t.Errorf("Place(nil) = %q", got)
	}
	if got := Place(&id); got != "folder f1" {
		t.Errorf("Place(id) = %q", got)
	}
}
