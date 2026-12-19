package client

import (
	"net/url"
)

// The channels of an outreach (OutreachType). A MAIL outreach owns a mail and is sent from Oba;
// a WHATSAPP or CALL outreach happens outside Oba and is recorded as done.
const (
	OutreachTypeMail     = "MAIL"
	OutreachTypeWhatsApp = "WHATSAPP"
	OutreachTypeCall     = "CALL"
)

// Outreach is one reach-out to one contact of a relation as the outreach endpoints return it.
// Contact is nil once the contact was deleted. SentTo and SentAt are set once it was sent or
// recorded as done: SentTo is the mail address of a MAIL, the phone of a WHATSAPP or CALL.
// MailSenderAddress is set for a sent MAIL only. Mail comes with the detail only (get, create,
// complete) and is nil for a WHATSAPP or CALL. The attachments of the mail are shrine
// attachments of entity type MAIL on Mail.ID, listed with ListAttachments.
type Outreach struct {
	ID                string              `json:"id"`
	Title             string              `json:"title"`
	Type              string              `json:"type"`
	Status            string              `json:"status"`
	RelationID        string              `json:"relationId"`
	Contact           *OutreachContact    `json:"contact"`
	SentTo            *string             `json:"sentTo"`
	SentAt            *string             `json:"sentAt"`
	MailSenderAddress *string             `json:"mailSenderAddress"`
	Mail              *OutreachMailDetail `json:"mail"`
	CreatedAt         string              `json:"createdAt"`
}

// OutreachContact is the contact an outreach goes to.
type OutreachContact struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// OutreachMailDetail is the own mail of a MAIL outreach. MailTemplateID is the mail template it
// was copied from, nil when it was written by hand or the template is gone. SignatureTemplateID
// is the SIGNATURE document template the send puts between the body and the footer, nil for
// none.
type OutreachMailDetail struct {
	ID                  string  `json:"id"`
	MailTemplateID      *string `json:"mailTemplateId"`
	SignatureTemplateID *string `json:"signatureTemplateId"`
	Subject             string  `json:"subject"`
	Body                string  `json:"body"`
	Language            string  `json:"language"`
}

// NewOutreach is the body of an outreach create (OutreachCreateRequest). Type is required. A
// MAIL takes exactly one of MailTemplateID and Mail; a WHATSAPP or CALL takes neither and no
// document templates. The API copies the PDF of each DocumentTemplateIDs entry onto the new mail
// as an attachment, in the create's transaction. CampaignID links the outreach to a campaign of
// the organization, nil for none. SignatureTemplateID, MAIL only, is a SIGNATURE document
// template in the mail's language, nil for none.
type NewOutreach struct {
	RelationID          string        `json:"relationId"`
	ContactID           string        `json:"contactId"`
	Title               string        `json:"title"`
	Type                string        `json:"type"`
	MailTemplateID      *string       `json:"mailTemplateId,omitempty"`
	Mail                *OutreachMail `json:"mail,omitempty"`
	DocumentTemplateIDs []string      `json:"documentTemplateIds"`
	CampaignID          *string       `json:"campaignId,omitempty"`
	SignatureTemplateID *string       `json:"signatureTemplateId,omitempty"`
}

// OutreachMail is a mail written for one outreach. The API requires its language.
type OutreachMail struct {
	Subject  string `json:"subject"`
	Body     string `json:"body"`
	Language string `json:"language"`
}

// ListOutreaches reads every outreach of the organization, newest first, filtered by the
// non-empty query values (relationId, status, campaignId, search).
func (c *Client) ListOutreaches(query url.Values) ([]Outreach, error) {
	return ListPages[Outreach](c, outreachesPath, query)
}

// GetOutreach reads one outreach with its detail; a MAIL carries its mail and the mail's id.
func (c *Client) GetOutreach(outreachID string) (Outreach, error) {
	body, err := c.Get(outreachesPath + "/" + url.PathEscape(outreachID))
	if err != nil {
		return Outreach{}, err
	}
	return parseData[Outreach](body, "outreach "+outreachID)
}

// DeleteOutreach deletes one outreach for good, in any status, with its test sends, its mail and
// the mail's attachments; the API allows it to an admin or owner only.
func (c *Client) DeleteOutreach(outreachID string) error {
	_, err := c.Delete(outreachesPath + "/" + url.PathEscape(outreachID))
	return err
}

// CreateOutreach stores a DRAFT outreach and returns its detail.
func (c *Client) CreateOutreach(outreach NewOutreach) (Outreach, error) {
	body, err := c.Post(outreachesPath, outreach)
	if err != nil {
		return Outreach{}, err
	}
	return parseData[Outreach](body, "the created outreach")
}

// CompleteOutreach records a DRAFT WHATSAPP or CALL outreach as done: the API sets it SENT, now,
// to the contact's phone, and returns its detail.
func (c *Client) CompleteOutreach(outreachID string) (Outreach, error) {
	body, err := c.Post(outreachesPath+"/"+url.PathEscape(outreachID)+"/complete", nil)
	if err != nil {
		return Outreach{}, err
	}
	return parseData[Outreach](body, "outreach "+outreachID)
}

// OutreachSend is the body of an outreach send (OutreachSendRequest): the mail sender the mail
// goes out from.
type OutreachSend struct {
	MailSenderID string `json:"mailSenderId"`
}

// SendOutreach sends a DRAFT or FAILED MAIL outreach through Microsoft Graph from the mailbox of
// mailSenderID and returns its detail, SENT. When Graph fails the API leaves the outreach FAILED,
// so it can be sent again.
func (c *Client) SendOutreach(outreachID, mailSenderID string) (Outreach, error) {
	body, err := c.Post(outreachesPath+"/"+url.PathEscape(outreachID)+"/send", OutreachSend{MailSenderID: mailSenderID})
	if err != nil {
		return Outreach{}, err
	}
	return parseData[Outreach](body, "outreach "+outreachID)
}

// OutreachTestSend is one test of a MAIL outreach's mail, sent to an internal address, as the
// API recorded it: a snapshot of what went out. MailSenderID is nil once the mail sender was
// deleted; MailSenderAddress keeps the mailbox it went out from.
type OutreachTestSend struct {
	ID                string   `json:"id"`
	OutreachID        string   `json:"outreachId"`
	SentTo            string   `json:"sentTo"`
	SentAt            string   `json:"sentAt"`
	MailSenderID      *string  `json:"mailSenderId"`
	MailSenderAddress *string  `json:"mailSenderAddress"`
	Subject           string   `json:"subject"`
	Body              string   `json:"body"`
	AttachmentNames   []string `json:"attachmentNames"`
}

// OutreachTestSendRequest is the body of a test send (OutreachTestSendRequest): the mail sender
// the test goes out from and the internal address it goes to.
type OutreachTestSendRequest struct {
	MailSenderID string `json:"mailSenderId"`
	Recipient    string `json:"recipient"`
}

// SendOutreachTest sends the mail of a MAIL outreach, as a send would, to recipient, an address
// of a member or a mail sender of the organization, and returns the record of it. The outreach
// itself is never changed.
func (c *Client) SendOutreachTest(outreachID, mailSenderID, recipient string) (OutreachTestSend, error) {
	body, err := c.Post(outreachTestSendsPath(outreachID), OutreachTestSendRequest{MailSenderID: mailSenderID, Recipient: recipient})
	if err != nil {
		return OutreachTestSend{}, err
	}
	return parseData[OutreachTestSend](body, "the test send of outreach "+outreachID)
}

// ListOutreachTestSends reads every test send of an outreach, newest first, in one call: the
// endpoint is not paged.
func (c *Client) ListOutreachTestSends(outreachID string) ([]OutreachTestSend, error) {
	body, err := c.Get(outreachTestSendsPath(outreachID))
	if err != nil {
		return nil, err
	}
	return parseData[[]OutreachTestSend](body, "the test sends of outreach "+outreachID)
}

// OutreachTestSendConversion is the body of a conversion (OutreachTestSendConversionRequest):
// the outreach whose test send the source becomes.
type OutreachTestSendConversion struct {
	TargetOutreachID string `json:"targetOutreachId"`
}

// ConvertOutreachToTestSend turns a SENT MAIL outreach that went to an internal address into a
// test send of targetOutreachID and returns that test send. The API deletes the source with its
// mail and attachments in the same transaction.
func (c *Client) ConvertOutreachToTestSend(outreachID, targetOutreachID string) (OutreachTestSend, error) {
	body, err := c.Post(outreachesPath+"/"+url.PathEscape(outreachID)+"/test-send-conversion",
		OutreachTestSendConversion{TargetOutreachID: targetOutreachID})
	if err != nil {
		return OutreachTestSend{}, err
	}
	return parseData[OutreachTestSend](body, "the conversion of outreach "+outreachID)
}

func outreachTestSendsPath(outreachID string) string {
	return outreachesPath + "/" + url.PathEscape(outreachID) + "/test-sends"
}

const outreachesPath = "/otak/outreaches"
