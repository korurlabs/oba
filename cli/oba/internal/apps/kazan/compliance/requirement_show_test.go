package compliance

import (
	"testing"
)

func TestJustificationLabel(t *testing.T) {
	if got := JustificationLabel(true); got != "Reason for inclusion" {
		t.Errorf("applicable: %q", got)
	}
	if got := JustificationLabel(false); got != "Justification" {
		t.Errorf("not applicable: %q", got)
	}
}
