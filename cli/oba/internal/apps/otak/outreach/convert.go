package outreach

import (
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ConversionTarget reads the target outreach and every source before anything is converted, so
// that the question names them and a source the API would refuse stops the run before the first
// deletion. Only a SENT MAIL source can become a test send, and only of a MAIL outreach; the API
// keeps every rule, the internal recipient included.
func ConversionTarget(c *client.Client, sourceIDs []string, targetID string) (client.Outreach, []client.Outreach, error) {
	target, err := c.GetOutreach(targetID)
	if err != nil {
		return client.Outreach{}, nil, err
	}
	if target.Type != client.OutreachTypeMail {
		return client.Outreach{}, nil, fmt.Errorf("outreach %s is a %s; only a MAIL outreach has test sends", targetID, target.Type)
	}
	sources := make([]client.Outreach, 0, len(sourceIDs))
	for _, id := range sourceIDs {
		source, err := c.GetOutreach(id)
		if err != nil {
			return client.Outreach{}, nil, err
		}
		if source.Type != client.OutreachTypeMail {
			return client.Outreach{}, nil, fmt.Errorf("outreach %s is a %s; only a MAIL outreach can become a test send", id, source.Type)
		}
		if source.Status != statusSent {
			return client.Outreach{}, nil, fmt.Errorf("outreach %s is %s; only a SENT outreach can become a test send", id, source.Status)
		}
		sources = append(sources, source)
	}
	return target, sources, nil
}

// Convert turns the source outreach into a test send of the target; the API deletes the source
// with its mail and attachments.
func Convert(c *client.Client, sourceID, targetID string) (client.OutreachTestSend, error) {
	return c.ConvertOutreachToTestSend(sourceID, targetID)
}

// ConvertQuestion is the question asked once before a conversion: the sources are deleted, so it
// names how many and the outreach they move to.
func ConvertQuestion(sources []client.Outreach, target client.Outreach) string {
	return fmt.Sprintf("Convert %d outreach(es) into test sends of %s (%s) and delete them with their mail and attachments?",
		len(sources), target.ID, orDash(target.Title))
}

// ConvertedLine is the line printed after each conversion: which outreach went into which.
func ConvertedLine(source, target client.Outreach) string {
	return fmt.Sprintf("Converted outreach %s (%s) into a test send of %s (%s)",
		source.ID, orDash(source.Title), target.ID, orDash(target.Title))
}
