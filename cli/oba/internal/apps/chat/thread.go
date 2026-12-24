package chat

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// ThreadOf returns the id of the thread messageID belongs to: the thread started on it, or the
// thread it was posted in. The message must be in channelID, so that a mistyped id never sends a
// reply to another conversation. When the message has no thread, start starts one on it; without
// start that is an error. Every call stays out of --json.
func ThreadOf(c *client.Client, channelID, messageID string, start bool) (string, error) {
	messageID = strings.TrimSpace(messageID)
	if !userinput.IsID(messageID) {
		return "", fmt.Errorf("--thread takes a message id, not %q", guardrail.OneLine(messageID))
	}
	lookup := c.Unrecorded()
	msg, err := GetMessage(lookup, messageID)
	if err != nil {
		return "", err
	}
	if !strings.EqualFold(msg.ChannelID, channelID) {
		return "", fmt.Errorf("message %s is not in channel %s", messageID, channelID)
	}
	switch {
	case msg.ThreadID != "":
		return msg.ThreadID, nil
	case msg.Thread != nil && msg.Thread.ThreadID != "":
		return msg.Thread.ThreadID, nil
	case !start:
		return "", fmt.Errorf("message %s has no thread", messageID)
	}
	return CreateThread(lookup, messageID)
}
