package chat

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// ThreadOf returns the id of the thread messageID belongs to: the thread started on it, or the
// thread it was posted in. The message must be in channelID, so that a mistyped id never reads
// another conversation. A message without a thread is an error. The read stays out of --json.
func ThreadOf(c *client.Client, channelID, messageID string) (string, error) {
	messageID = strings.TrimSpace(messageID)
	if !userinput.IsID(messageID) {
		return "", fmt.Errorf("--thread takes a message id, not %q", guardrail.OneLine(messageID))
	}
	msg, err := GetMessage(c.Unrecorded(), messageID)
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
	}
	return "", fmt.Errorf("message %s has no thread", messageID)
}
