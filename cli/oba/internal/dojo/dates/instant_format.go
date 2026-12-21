package dates

import (
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

const (
	// instantDisplayLayout is how an instant is shown: minutes in the viewer's zone.
	instantDisplayLayout = "2006-01-02 15:04"
	// instantOffsetLayout adds the viewer's UTC offset, for a moment the reader may compare
	// with one shown in another zone, such as an expiry.
	instantOffsetLayout = "2006-01-02 15:04 -07:00"
)

// FormatInstant renders an API instant in the zone of the machine the CLI runs on, the viewer's
// zone. A value that does not parse is shown as the API sent it, on one terminal-safe line.
func FormatInstant(instant string) string {
	return formatLocal(instant, instantDisplayLayout)
}

// FormatInstantWithOffset renders an API instant in the viewer's zone followed by that zone's
// UTC offset, such as 2027-04-01 00:59 +03:00. A value that does not parse is shown as sent.
func FormatInstantWithOffset(instant string) string {
	return formatLocal(instant, instantOffsetLayout)
}

// FormatInstantDate renders the viewer's calendar day of an API instant, YYYY-MM-DD, so that an
// expiry at the end of a day reads as that day for the viewer. A value that does not parse is
// shown as sent.
func FormatInstantDate(instant string) string {
	return formatLocal(instant, time.DateOnly)
}

// InstantPassed reports whether an API instant is at or before now. A value that does not parse
// has not passed, so nothing is marked past on a value the CLI cannot read.
func InstantPassed(instant string, now time.Time) bool {
	t, err := time.Parse(time.RFC3339Nano, instant)
	return err == nil && !t.After(now)
}

// formatLocal parses an RFC 3339 instant and formats it in the viewer's zone with layout.
func formatLocal(instant, layout string) string {
	t, err := time.Parse(time.RFC3339Nano, instant)
	if err != nil {
		return guardrail.OneLine(instant)
	}
	return t.Local().Format(layout)
}
