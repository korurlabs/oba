package compliance

import "github.com/korurlabs/oba-cli/internal/dojo/client"

// SetOutcome records outcome on the control arg names and returns the control with the status the
// API derived from it. A value that is not an outcome is refused before any call. The control is read
// first and the outcome is sent against the version read, so a change made since by someone else is
// refused, not undone.
func SetOutcome(c *client.Client, arg, outcome string) (client.ComplianceControlDetail, error) {
	parsed, err := ParseOutcome(outcome)
	if err != nil {
		return client.ComplianceControlDetail{}, err
	}
	ch, err := ResolveControlDetail(c, arg)
	if err != nil {
		return client.ComplianceControlDetail{}, err
	}
	updated, err := c.SetComplianceControlOutcome(ch.ID, parsed, ch.Version)
	if err != nil {
		return client.ComplianceControlDetail{}, explainStale(err, ch.Key)
	}
	return updated, nil
}
