package compliance

import "github.com/korurlabs/oba-cli/internal/dojo/client"

// SetStatus sets the status of the control arg names, and nothing else, and returns the control. A
// value that is not a status is refused before any call. The control is read first and the status
// is sent against the version read, so a change made since by someone else is refused, not undone.
func SetStatus(c *client.Client, arg, status string) (client.ComplianceControlDetail, error) {
	parsed, err := ParseStatus(status)
	if err != nil {
		return client.ComplianceControlDetail{}, err
	}
	ch, err := ResolveControlDetail(c, arg)
	if err != nil {
		return client.ComplianceControlDetail{}, err
	}
	updated, err := c.SetComplianceControlStatus(ch.ID, parsed, ch.Version)
	if err != nil {
		return client.ComplianceControlDetail{}, explainStale(err, ch.Key)
	}
	return updated, nil
}
