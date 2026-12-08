package compliance

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// syncRefusal is the API's refusal of a manual discovery sync, worded as what the user can do
// about it. It unwraps to the API error, so the exit status stays the one of every API error.
type syncRefusal struct {
	message string
	err     *client.APIError
}

func (e *syncRefusal) Error() string {
	return e.message
}

func (e *syncRefusal) Unwrap() error {
	return e.err
}

// SyncDiscovery syncs every discovery source of the organization now and returns their states.
// The sync is refused while every source runs, or while every source ran less than five minutes
// ago; the client does not wait out that refusal, since the user can do something else meanwhile,
// and the error says how long the wait is.
func SyncDiscovery(c *client.Client) ([]client.ComplianceDiscoverySource, error) {
	sources, err := c.WithoutRateWait().SyncComplianceDiscovery()
	if err != nil {
		return nil, explainSyncRefusal(err)
	}
	return sources, nil
}

// explainSyncRefusal turns the API's refusals of a manual sync into a message; any other error is
// returned as it is.
func explainSyncRefusal(err error) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	// The cooldown is read from the status: a 429 body carries no details, and its wait comes
	// only from the Retry-After header.
	switch {
	case apiErr.Code == client.CodeComplianceDiscoveryRunning:
		return &syncRefusal{message: "every discovery source is syncing already; run 'asset sync' again when it ends", err: apiErr}
	case apiErr.Status == http.StatusTooManyRequests:
		msg := "every discovery source synced less than 5 minutes ago; try again later"
		if apiErr.RetryAfter > 0 {
			msg = fmt.Sprintf("every discovery source synced less than 5 minutes ago; try again in %s",
				apiErr.RetryAfter.Round(time.Second))
		}
		return &syncRefusal{message: msg, err: apiErr}
	}
	return err
}

// PrintDiscoverySources writes one line per source: its last run, the counts of new and missing
// finds, and its error or that it is running.
func PrintDiscoverySources(out io.Writer, sources []client.ComplianceDiscoverySource) {
	if len(sources) == 0 {
		_, _ = fmt.Fprintln(out, "No discovery sources are connected.")
		return
	}
	for _, s := range sources {
		state := "never ran"
		if s.LastRunAt != nil {
			state = "last run " + dates.FormatInstant(*s.LastRunAt)
		}
		line := fmt.Sprintf("%s: %s, %d new, %d missing", guardrail.OneLine(s.Source), state, s.NewCount, s.MissingCount)
		if s.Running {
			line += ", running"
		}
		if s.LastError != nil && *s.LastError != "" {
			line += ", failed: " + guardrail.OneLine(*s.LastError)
		}
		_, _ = fmt.Fprintln(out, line)
	}
}
