package client

import (
	"encoding/json"
	"net/url"
	"strconv"
)

const (
	chatSpacesPath   = "/chat/spaces"
	chatChannelsPath = "/chat/channels"
	chatMessagesPath = "/chat/messages"

	// ChatMaxLimit is the largest page of messages the API returns.
	ChatMaxLimit = 50
)

// ChatSpace is the part of a ChatSpaceResponse the CLI reads.
type ChatSpace struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	Member      bool   `json:"member"`
	MemberCount int    `json:"memberCount"`
}

// ChatChannel is the part of a ChatChannelResponse the CLI reads. SpaceID is empty for a channel
// with a purpose, which every member reads.
type ChatChannel struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Slug    string `json:"slug"`
	Type    string `json:"type"`
	SpaceID string `json:"spaceId"`
	Topic   string `json:"topic"`
}

// ChatUser is one person a message names, or an active member of the organization.
type ChatUser struct {
	UserID    string `json:"userId"`
	FirstName string `json:"firstName"`
	LastName  string `json:"lastName"`
	Email     string `json:"email"`
}

// ChatCard is what the CLI prints of the daily update or pull request a message stands for: its
// plain text, the same for every reader.
type ChatCard struct {
	SummaryText string `json:"summaryText"`
}

// ChatTicketRef is a ticket a message names, with its key and title when the message was sent.
type ChatTicketRef struct {
	TicketID    string `json:"ticketId"`
	TicketKey   string `json:"ticketKey"`
	TicketTitle string `json:"ticketTitle"`
}

// ChatMessage is the part of a ChatMessageResponse the CLI reads. Author is nil for the placeholder
// of a deleted thread root. DailyUpdate is nil when the reader may not read the update, and
// PullRequestShare when the share was deleted; their ids stay set then. SystemEvent names what a
// system message of a group chat records, about the users of SystemUserIDs.
type ChatMessage struct {
	ID                 string              `json:"id"`
	ChannelID          string              `json:"channelId"`
	Author             *ChatUser           `json:"author"`
	Content            string              `json:"content"`
	CreatedAt          string              `json:"createdAt"`
	Attachments        []json.RawMessage   `json:"attachments"`
	DailyUpdateID      string              `json:"dailyUpdateId"`
	DailyUpdate        *ChatCard           `json:"dailyUpdate"`
	PullRequestShareID string              `json:"pullRequestShareId"`
	PullRequestShare   *ChatCard           `json:"pullRequestShare"`
	SystemEvent        string              `json:"systemEvent"`
	SystemUserIDs      []string            `json:"systemUserIds"`
	Users              map[string]ChatUser `json:"users"`
	TicketRefs         []ChatTicketRef     `json:"ticketRefs"`
}

// ChatMessagePage is one ChatMessagePageResponse: messages oldest first.
type ChatMessagePage struct {
	Items    []ChatMessage `json:"items"`
	HasOlder bool          `json:"hasOlder"`
}

// ListChatSpaces reads the spaces the caller sees, in the organization's order.
func (c *Client) ListChatSpaces() ([]ChatSpace, error) {
	body, err := c.Get(chatSpacesPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]ChatSpace](body, "the spaces")
}

// ListChatChannels reads the channels the caller sees, each also as the API sent it, so that a
// filtered list keeps the API's shape for --json.
func (c *Client) ListChatChannels() ([]ChatChannel, []json.RawMessage, error) {
	body, err := c.Get(chatChannelsPath)
	if err != nil {
		return nil, nil, err
	}
	channels, err := parseData[[]ChatChannel](body, "the channels")
	if err != nil {
		return nil, nil, err
	}
	raw, err := parseData[[]json.RawMessage](body, "the channels")
	if err != nil {
		return nil, nil, err
	}
	return channels, raw, nil
}

// ListChatMessages reads the newest limit messages of the channel, oldest first.
func (c *Client) ListChatMessages(channelID string, limit int) (ChatMessagePage, error) {
	q := url.Values{"channelId": {channelID}, "limit": {strconv.Itoa(limit)}}
	body, err := c.Get(chatMessagesPath + "?" + q.Encode())
	if err != nil {
		return ChatMessagePage{}, err
	}
	return parseData[ChatMessagePage](body, "the messages")
}
