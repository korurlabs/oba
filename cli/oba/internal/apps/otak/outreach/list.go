package outreach

import (
	"fmt"
	"io"
	"net/url"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ListFilter narrows a list; an empty field does not filter. Search is passed to the API's search
// as given.
type ListFilter struct {
	RelationID string
	Status     string
	CampaignID string
	Search     string
}

// List reads the outreaches of the organization, newest first, narrowed by every non-empty field
// of the filter.
func List(c *client.Client, filter ListFilter) ([]client.Outreach, error) {
	q := url.Values{}
	if filter.RelationID != "" {
		q.Set("relationId", filter.RelationID)
	}
	if filter.CampaignID != "" {
		q.Set("campaignId", filter.CampaignID)
	}
	if status := strings.TrimSpace(filter.Status); status != "" {
		q.Set("status", strings.ToUpper(status))
	}
	if search := strings.TrimSpace(filter.Search); search != "" {
		q.Set("search", search)
	}
	return c.ListOutreaches(q)
}

// PrintList writes the outreaches as one table: title, channel, status, contact, the mail
// address or phone it went to, when, from which mailbox (MAIL only), and id.
func PrintList(out io.Writer, outreaches []client.Outreach) error {
	if len(outreaches) == 0 {
		_, _ = fmt.Fprintln(out, "No outreaches.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "TITLE\tTYPE\tSTATUS\tCONTACT\tSENT TO\tSENT AT\tSENDER\tID")
	for _, o := range outreaches {
		contact := "-"
		if o.Contact != nil {
			contact = orDash(o.Contact.Name)
		}
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", orDash(o.Title), orDash(o.Type), orDash(o.Status), contact,
			optional(o.SentTo), optional(o.SentAt), optional(o.MailSenderAddress), orDash(o.ID))
	}
	return w.Flush()
}
