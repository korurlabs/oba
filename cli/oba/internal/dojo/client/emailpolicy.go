package client

import (
	"fmt"
	"net/url"
)

// The guest policies of an organization's e-mail rule, as OrganizationGuestEmailPolicy names them.
const (
	GuestPolicyAnyDomain      = "ANY_DOMAIN"
	GuestPolicyAllowedDomains = "ALLOWED_DOMAINS"
	GuestPolicyNoGuests       = "NO_GUESTS"
)

// EmailPolicy is the e-mail rule of an organization (OrganizationEmailPolicyResponse in a
// response, OrganizationEmailPolicyUpdateRequest in an update): the domains its members' e-mail
// addresses must be on, alphabetical, where an empty list allows every domain, and how guests
// are treated.
type EmailPolicy struct {
	AllowedDomains []string `json:"allowedDomains"`
	GuestPolicy    string   `json:"guestPolicy"`
}

// GetEmailPolicy reads the e-mail rule of the client's organization. It needs the ADMIN role.
func (c *Client) GetEmailPolicy() (EmailPolicy, error) {
	path, err := c.emailPolicyPath()
	if err != nil {
		return EmailPolicy{}, err
	}
	body, err := c.Get(path)
	if err != nil {
		return EmailPolicy{}, err
	}
	return parseData[EmailPolicy](body, "the e-mail policy")
}

// UpdateEmailPolicy replaces the e-mail rule of the client's organization and returns the rule
// now in force. It needs the ADMIN role; existing members and invitations are left as they are.
func (c *Client) UpdateEmailPolicy(policy EmailPolicy) (EmailPolicy, error) {
	path, err := c.emailPolicyPath()
	if err != nil {
		return EmailPolicy{}, err
	}
	if policy.AllowedDomains == nil {
		// The API requires the list; an empty one, not null, means every domain.
		policy.AllowedDomains = []string{}
	}
	body, err := c.Put(path, policy)
	if err != nil {
		return EmailPolicy{}, err
	}
	stored, err := parseData[EmailPolicy](body, "the e-mail policy")
	if err != nil {
		return EmailPolicy{}, fmt.Errorf("the e-mail policy was updated, but %w", err)
	}
	return stored, nil
}

func (c *Client) emailPolicyPath() (string, error) {
	if c.OrgID == "" {
		return "", errNoOrganization
	}
	return "/organizations/" + url.PathEscape(c.OrgID) + "/email-policy", nil
}
