package chat

import (
	"encoding/json"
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
