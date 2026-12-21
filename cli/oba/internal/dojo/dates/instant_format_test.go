package dates

import (
	"testing"
	"time"
)

// inZone runs the test with the machine's zone set to loc, the viewer's zone the formatters use.
func inZone(t *testing.T, loc *time.Location) {
	t.Helper()
	saved := time.Local
	time.Local = loc
	t.Cleanup(func() { time.Local = saved })
}

func TestFormatInstantWithOffset(t *testing.T) {
	inZone(t, time.FixedZone("TRT", 3*60*60))
	if got := FormatInstantWithOffset("2027-03-31T21:59:59Z"); got != "2027-04-01 00:59 +03:00" {
		t.Fatalf("FormatInstantWithOffset = %q", got)
	}
	if got := FormatInstantWithOffset("not\na date"); got == "not\na date" {
		t.Fatalf("FormatInstantWithOffset kept a line break: %q", got)
	}
}

func TestFormatInstantDateIsTheViewersDay(t *testing.T) {
	instant := "2027-03-31T21:59:59Z"
	inZone(t, time.FixedZone("TRT", 3*60*60))
	if got := FormatInstantDate(instant); got != "2027-04-01" {
		t.Fatalf("FormatInstantDate east of UTC = %q", got)
	}
	inZone(t, time.FixedZone("EDT", -4*60*60))
	if got := FormatInstantDate(instant); got != "2027-03-31" {
		t.Fatalf("FormatInstantDate west of UTC = %q", got)
	}
	if got := FormatInstantDate("2027-03-31"); got != "2027-03-31" {
		t.Fatalf("FormatInstantDate of an unparsed value = %q", got)
	}
}

func TestInstantPassed(t *testing.T) {
	now := time.Date(2027, 3, 31, 22, 0, 0, 0, time.UTC)
	tests := []struct {
		instant string
		want    bool
	}{
		{"2027-03-31T21:59:59Z", true},
		{"2027-04-01T01:00:00+03:00", true},
		{"2027-03-31T22:00:01Z", false},
		{"2027-03-31", false},
	}
	for _, tt := range tests {
		if got := InstantPassed(tt.instant, now); got != tt.want {
			t.Errorf("InstantPassed(%q) = %v, want %v", tt.instant, got, tt.want)
		}
	}
}
