// Package chat reads and sends the messages of Korur Chat: the spaces and channels a member reads,
// the messages of a channel or a thread, and direct messages to another member.
package chat

import (
	"encoding/json"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

const (
	spacesPath   = "/chat/spaces"
	channelsPath = "/chat/channels"
	membersPath  = "/chat/members"
	messagesPath = "/chat/messages"
	threadsPath  = "/chat/threads"
	directPath   = "/chat/direct"

	// MaxLimit is the largest page of messages the API returns.
	MaxLimit = 50
)

// Space is the part of a ChatSpaceResponse the CLI reads.
type Space struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	Member      bool   `json:"member"`
	MemberCount int    `json:"memberCount"`
}

// Channel is the part of a ChatChannelResponse the CLI reads. SpaceID is empty for a channel with
// a purpose, which every member reads.
type Channel struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Slug    string `json:"slug"`
	Type    string `json:"type"`
	Purpose string `json:"purpose"`
	SpaceID string `json:"spaceId"`
	Topic   string `json:"topic"`
	Member  bool   `json:"member"`
}

// Member is one ChatMemberResponse: an active member of the organization.
type Member struct {
	UserID    string `json:"userId"`
	FirstName string `json:"firstName"`
	LastName  string `json:"lastName"`
	Email     string `json:"email"`
}

// Name is the member's "first last", else the e-mail, on one terminal-safe line.
func (m Member) Name() string {
	return guardrail.PersonName(m.FirstName, m.LastName, m.Email)
}

// Message is the part of a ChatMessageResponse the CLI reads. Author is nil for the placeholder of
// a deleted thread root; Thread is set on a message a thread starts on.
type Message struct {
	ID          string            `json:"id"`
	ChannelID   string            `json:"channelId"`
	ThreadID    string            `json:"threadId"`
	Deleted     bool              `json:"deleted"`
	Author      *Member           `json:"author"`
	Content     string            `json:"content"`
	CreatedAt   string            `json:"createdAt"`
	Attachments []json.RawMessage `json:"attachments"`
	Thread      *struct {
		ThreadID     string `json:"threadId"`
		MessageCount int    `json:"messageCount"`
	} `json:"thread"`
	Users map[string]Member `json:"users"`
}

// MessagePage is one ChatMessagePageResponse: messages oldest first.
type MessagePage struct {
	Items    []Message `json:"items"`
	HasOlder bool      `json:"hasOlder"`
}

// envelope is the CustomResponse shape every call answers with.
type envelope[T any] struct {
	Data T `json:"data"`
}

// parse reads the data of an answer; what names it in the error.
func parse[T any](body []byte, what string) (T, error) {
	var resp envelope[T]
	if err := json.Unmarshal(body, &resp); err != nil {
		var zero T
		return zero, fmt.Errorf("failed to read %s: %w", what, err)
	}
	return resp.Data, nil
}

// trimChannelRef drops the "#" a user may type before a channel name, as the chat shows it.
func trimChannelRef(arg string) string {
	return strings.TrimPrefix(strings.TrimSpace(arg), "#")
}
