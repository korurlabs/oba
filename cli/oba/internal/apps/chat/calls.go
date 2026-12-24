package chat

import (
	"crypto/rand"
	"encoding/json"
	"fmt"
	"net/url"
	"strconv"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ListSpaces reads the spaces the caller sees, in the organization's order.
func ListSpaces(c *client.Client) ([]Space, error) {
	body, err := c.Get(spacesPath)
	if err != nil {
		return nil, err
	}
	return parse[[]Space](body, "the spaces")
}

// ListChannels reads the channels the caller sees, each also as the API sent it, so that a
// filtered list keeps the API's shape for --json.
func ListChannels(c *client.Client) ([]Channel, []json.RawMessage, error) {
	body, err := c.Get(channelsPath)
	if err != nil {
		return nil, nil, err
	}
	channels, err := parse[[]Channel](body, "the channels")
	if err != nil {
		return nil, nil, err
	}
	raw, err := parse[[]json.RawMessage](body, "the channels")
	if err != nil {
		return nil, nil, err
	}
	return channels, raw, nil
}

// ListMembers reads every active member of the organization. The search filter is not used: it
// matches partially, and a member found by it could receive a message meant for another.
func ListMembers(c *client.Client) ([]Member, error) {
	body, err := c.Get(membersPath)
	if err != nil {
		return nil, err
	}
	return parse[[]Member](body, "the members")
}

// GetMessage reads one live message as the caller sees it.
func GetMessage(c *client.Client, messageID string) (Message, error) {
	body, err := c.Get(messagesPath + "/" + url.PathEscape(messageID))
	if err != nil {
		return Message{}, err
	}
	return parse[Message](body, "the message")
}

// ListMessages reads the newest limit messages of the channel, or of the thread when threadID is
// set, oldest first.
func ListMessages(c *client.Client, channelID, threadID string, limit int) (MessagePage, error) {
	q := url.Values{"limit": {strconv.Itoa(limit)}}
	path := messagesPath
	if threadID != "" {
		path = threadsPath + "/" + url.PathEscape(threadID) + "/messages"
	} else {
		q.Set("channelId", channelID)
	}
	body, err := c.Get(path + "?" + q.Encode())
	if err != nil {
		return MessagePage{}, err
	}
	return parse[MessagePage](body, "the messages")
}

// CreateThread starts a thread on the channel message rootMessageID, with the default title the
// API derives from it, and returns the thread id.
func CreateThread(c *client.Client, rootMessageID string) (string, error) {
	body, err := c.Post(threadsPath, map[string]string{"rootMessageId": rootMessageID})
	if err != nil {
		return "", err
	}
	thread, err := parse[struct {
		ID string `json:"id"`
	}](body, "the thread")
	return thread.ID, err
}

// OpenDirect returns the id of the caller's direct message channel with userID; the API creates it
// the first time and returns the same one afterwards.
func OpenDirect(c *client.Client, userID string) (string, error) {
	body, err := c.Post(directPath, map[string]string{"userId": userID})
	if err != nil {
		return "", err
	}
	conversation, err := parse[struct {
		ID string `json:"id"`
	}](body, "the direct message")
	return conversation.ID, err
}

// messageRequest is the ChatMessageCreateRequest the "message" part carries.
type messageRequest struct {
	Content     string `json:"content"`
	ChannelID   string `json:"channelId"`
	ThreadID    string `json:"threadId,omitempty"`
	ClientNonce string `json:"clientNonce"`
}

// Send posts text to the channel, or to the thread when threadID is set. The client nonce makes a
// retried send return the stored message instead of posting it twice.
func Send(c *client.Client, channelID, threadID, text string) (Message, error) {
	part, err := json.Marshal(messageRequest{Content: text, ChannelID: channelID, ThreadID: threadID, ClientNonce: rand.Text()})
	if err != nil {
		return Message{}, fmt.Errorf("failed to encode the message: %w", err)
	}
	body, err := c.PostMultipart(messagesPath, []client.Part{{Name: "message", ContentType: "application/json", Data: part}})
	if err != nil {
		return Message{}, err
	}
	return parse[Message](body, "the sent message")
}
