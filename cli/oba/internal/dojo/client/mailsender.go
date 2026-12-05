package client

import (
	"fmt"
	"net/http"
	"net/url"
	"strings"
)

// The kinds of mailbox a mail sender is (EmailType). The API looks a PERSONAL mailbox up by the
// user principal name and a SHARED one by its mail address.
const (
	EmailTypePersonal = "PERSONAL"
	EmailTypeShared   = "SHARED"
)

// CodeMailSenderNotFound is the API's code for a mail sender the organization does not have.
const CodeMailSenderNotFound = "OTK_NOT_006"

// MailSender is a mailbox of the organization that outreach mail is sent from, as the mail
// sender list returns it. AddedBy is the user who added it.
type MailSender struct {
	ID          string `json:"id"`
	MailAddress string `json:"mailAddress"`
	Type        string `json:"type"`
	AddedBy     string `json:"addedBy"`
	CreatedAt   string `json:"createdAt"`
}

// NewMailSender is the body of a mail sender create (MailSenderCreateRequest); both fields are
// required.
type NewMailSender struct {
	Type        string `json:"type"`
	MailAddress string `json:"mailAddress"`
}

// ListMailSenders reads every mail sender of the organization, ordered by mail address, in one
// call: the endpoint is not paged.
func (c *Client) ListMailSenders() ([]MailSender, error) {
	body, err := c.Get(mailSendersPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]MailSender](body, "the mail senders")
}

// CreateMailSender adds a mailbox as a mail sender and returns it; the API checks that the
// mailbox exists and allows it to organization admins and owners only.
func (c *Client) CreateMailSender(in NewMailSender) (MailSender, error) {
	body, err := c.Post(mailSendersPath, in)
	if err != nil {
		return MailSender{}, err
	}
	sender, err := parseData[MailSender](body, "the created mail sender")
	if err != nil {
		return MailSender{}, fmt.Errorf("the mail sender was added, but the response could not be read: %w", err)
	}
	return sender, nil
}

// DeleteMailSender deletes a mail sender; outreaches sent from it stay sent. The API allows it to
// organization admins and owners only.
func (c *Client) DeleteMailSender(mailSenderID string) error {
	_, err := c.Delete(mailSendersPath + "/" + url.PathEscape(mailSenderID))
	return err
}

// FindMailSender resolves ref, a mail sender id or a mail address with case ignored, against the
// organization's mail senders. An address is unique per organization with case ignored, so a ref
// matches at most one. A miss is a 404 APIError, as the API reports an unknown sender, so that it
// exits with the status of a missing resource.
func (c *Client) FindMailSender(ref string) (MailSender, error) {
	senders, err := c.ListMailSenders()
	if err != nil {
		return MailSender{}, err
	}
	ref = strings.TrimSpace(ref)
	for _, sender := range senders {
		if sender.ID == ref || strings.EqualFold(sender.MailAddress, ref) {
			return sender, nil
		}
	}
	return MailSender{}, &APIError{
		Status:  http.StatusNotFound,
		Code:    CodeMailSenderNotFound,
		Message: fmt.Sprintf("no mail sender %s in this organization; 'oba otak mail-sender list' lists them", ref),
	}
}

const mailSendersPath = "/otak/mail-senders"
