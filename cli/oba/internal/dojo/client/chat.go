package client

import (
	"crypto/rand"
	"encoding/json"
	"fmt"
	"net/url"
	"strconv"
)

const (
	chatSpacesPath   = "/chat/spaces"
	chatChannelsPath = "/chat/channels"
	chatMembersPath  = "/chat/members"
	chatMessagesPath = "/chat/messages"
	chatThreadsPath  = "/chat/threads"
	chatDirectPath   = "/chat/direct"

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
	// Member is false in a message's users for a person who left the organization; an author and a
	// listed member carry no such field.
	Member bool `json:"member"`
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
// system message of a group chat records, about the users of SystemUserIDs. ThreadID is set on a
// message of a thread, Thread on a message a thread starts on, deleted or not.
type ChatMessage struct {
	ID                 string              `json:"id"`
	ChannelID          string              `json:"channelId"`
	ThreadID           string              `json:"threadId"`
	Thread             *ChatThreadSummary  `json:"thread"`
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

// ChatThreadSummary is the part of a ChatThreadSummaryResponse the CLI reads.
type ChatThreadSummary struct {
	ThreadID     string `json:"threadId"`
	MessageCount int    `json:"messageCount"`
}

// ChatThread is the part of a ChatThreadResponse the CLI reads.
type ChatThread struct {
	ID        string `json:"id"`
	ChannelID string `json:"channelId"`
}

// ChatMessageCreateRequest is the "message" part of POST /chat/messages. An empty ThreadID posts to
// the channel itself.
type ChatMessageCreateRequest struct {
	Content     string `json:"content"`
	ChannelID   string `json:"channelId"`
	ThreadID    string `json:"threadId,omitempty"`
	ClientNonce string `json:"clientNonce"`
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

// ListChatMembers reads every active member of the organization. The search filter is not used: it
// matches partially, and a member found by it could receive a message meant for another.
func (c *Client) ListChatMembers() ([]ChatUser, error) {
	body, err := c.Get(chatMembersPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]ChatUser](body, "the members")
}

// ListChatMessages reads the newest limit messages of the channel, or of the thread when threadID
// is set, oldest first.
func (c *Client) ListChatMessages(channelID, threadID string, limit int) (ChatMessagePage, error) {
	q := url.Values{"limit": {strconv.Itoa(limit)}}
	path := chatMessagesPath
	if threadID != "" {
		path = chatThreadPath(threadID) + "/messages"
	} else {
		q.Set("channelId", channelID)
	}
	body, err := c.Get(path + "?" + q.Encode())
	if err != nil {
		return ChatMessagePage{}, err
	}
	return parseData[ChatMessagePage](body, "the messages")
}

// GetChatMessage reads one live message as the caller sees it; a deleted one is a 404.
func (c *Client) GetChatMessage(messageID string) (ChatMessage, error) {
	body, err := c.Get(chatMessagesPath + "/" + url.PathEscape(messageID))
	if err != nil {
		return ChatMessage{}, err
	}
	return parseData[ChatMessage](body, "the message")
}

// SendChatMessage posts text to the channel, or to the thread when threadID is set, and returns the
// stored message. The client nonce makes a retried send return that message instead of posting it
// twice.
func (c *Client) SendChatMessage(channelID, threadID, text string) (ChatMessage, error) {
	part, err := json.Marshal(ChatMessageCreateRequest{Content: text, ChannelID: channelID, ThreadID: threadID, ClientNonce: rand.Text()})
	if err != nil {
		return ChatMessage{}, fmt.Errorf("failed to encode the message: %w", err)
	}
	body, err := c.PostMultipart(chatMessagesPath, []Part{{Name: "message", ContentType: "application/json", Data: part}})
	if err != nil {
		return ChatMessage{}, err
	}
	return parseData[ChatMessage](body, "the sent message")
}

func chatThreadPath(threadID string) string {
	return chatThreadsPath + "/" + url.PathEscape(threadID)
}

// GetChatThread reads one thread, also when the message it starts on was deleted.
func (c *Client) GetChatThread(threadID string) (ChatThread, error) {
	body, err := c.Get(chatThreadPath(threadID))
	if err != nil {
		return ChatThread{}, err
	}
	return parseData[ChatThread](body, "the thread")
}

// CreateChatThread starts a thread on the channel message rootMessageID, with the default title the
// API derives from it.
func (c *Client) CreateChatThread(rootMessageID string) (ChatThread, error) {
	body, err := c.Post(chatThreadsPath, map[string]string{"rootMessageId": rootMessageID})
	if err != nil {
		return ChatThread{}, err
	}
	return parseData[ChatThread](body, "the created thread")
}

// OpenChatDirect returns the caller's direct message channel with userID; the API creates it the
// first time and returns the same one afterwards.
func (c *Client) OpenChatDirect(userID string) (ChatChannel, error) {
	body, err := c.Post(chatDirectPath, map[string]string{"userId": userID})
	if err != nil {
		return ChatChannel{}, err
	}
	return parseData[ChatChannel](body, "the direct message")
}
