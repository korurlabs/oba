package permission

import (
	"strings"
	"testing"
)

func TestParseLevel(t *testing.T) {
	if level, err := ParseLevel(" Edit "); err != nil || level != "EDIT" {
		t.Errorf("level %q err %v", level, err)
	}
	if _, err := ParseLevel(""); err == nil || !strings.Contains(err.Error(), "--level is required: use one of view, edit, manage") {
		t.Errorf("err = %v", err)
	}
	if _, err := ParseLevel("owner"); err == nil || !strings.Contains(err.Error(), `invalid level "owner"`) {
		t.Errorf("err = %v", err)
	}
}
