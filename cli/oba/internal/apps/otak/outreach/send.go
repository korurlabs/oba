package outreach

import (
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// statusSent is the status of an outreach that went out; the API sends it no second time.
const statusSent = "SENT"

// SendTarget reads the outreach and resolves the mail sender ref, an id or a mail address, so
// that the question before a send names both. A WHATSAPP or CALL and a SENT outreach are refused
// here only so that the question is never asked about a send the API would refuse; the API keeps
// every rule. A FAILED outreach passes, since it can be sent again.
func SendTarget(c *client.Client, outreachID, senderRef string) (client.Outreach, client.MailSender, error) {
	o, err := c.GetOutreach(outreachID)
	if err != nil {
		return client.Outreach{}, client.MailSender{}, err
	}
	if o.Type != client.OutreachTypeMail {
		return client.Outreach{}, client.MailSender{}, fmt.Errorf(
			"outreach %s is a %s; record it with 'oba otak outreach complete %s'", outreachID, o.Type, outreachID)
	}
	if o.Status == statusSent {
		return client.Outreach{}, client.MailSender{}, fmt.Errorf("outreach %s was already sent", outreachID)
	}
	sender, err := c.FindMailSender(senderRef)
	if err != nil {
		return client.Outreach{}, client.MailSender{}, err
	}
	return o, sender, nil
}

// Send sends the mail of a MAIL outreach from the mailbox of mailSenderID and returns the
// outreach as the API left it, SENT.
func Send(c *client.Client, outreachID, mailSenderID string) (client.Outreach, error) {
	return c.SendOutreach(outreachID, mailSenderID)
}

// SendQuestion is the question asked before a send: a sent mail cannot be recalled, so it names
// the outreach, the contact and the mailbox.
func SendQuestion(o client.Outreach, sender client.MailSender) string {
	contact := "-"
	if o.Contact != nil {
		contact = orDash(o.Contact.Name)
	}
	return fmt.Sprintf("Send outreach \"%s\" to %s from %s?", orDash(o.Title), contact, orDash(sender.MailAddress))
}

// SentLine is the line printed after a send: where the mail went and from which mailbox.
func SentLine(o client.Outreach) string {
	return fmt.Sprintf("Sent outreach %s (%s, %s, %s to %s from %s)",
		o.ID, orDash(o.Title), o.Type, o.Status, optional(o.SentTo), optional(o.MailSenderAddress))
}
