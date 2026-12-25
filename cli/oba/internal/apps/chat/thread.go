package chat

import (
	"errors"
	"fmt"
	"net/http"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// ThreadOf returns the id of the thread that id names in channelID. A message id names the thread
// started on it, or the thread it was posted in; a thread id names itself, which reaches the thread
// of a deleted message. The thread must be in channelID, so that a mistyped id never sends a reply
// to another conversation. When a message has no thread, start starts one on it; without start that
// is an error. Every call stays out of --json.
func ThreadOf(c *client.Client, channelID, id string, start bool) (string, error) {
	id = strings.TrimSpace(id)
	if !userinput.IsID(id) {
		return "", fmt.Errorf("--thread takes a message id, not %q", guardrail.OneLine(id))
	}
	lookup := c.Unrecorded()
	msg, err := lookup.GetChatMessage(id)
	if isNotFound(err) {
		return threadByID(lookup, channelID, id)
	}
	if err != nil {
		return "", err
	}
	if !strings.EqualFold(msg.ChannelID, channelID) {
		return "", fmt.Errorf("message %s is not in channel %s", id, channelID)
	}
	switch {
	case msg.ThreadID != "":
		return msg.ThreadID, nil
	case msg.Thread != nil && msg.Thread.ThreadID != "":
		return msg.Thread.ThreadID, nil
	case !start:
		return "", fmt.Errorf("message %s has no thread", id)
	}
	thread, err := lookup.CreateChatThread(id)
	return thread.ID, err
}

// threadByID returns id when it is a thread of channelID.
func threadByID(lookup *client.Client, channelID, id string) (string, error) {
	thread, err := lookup.GetChatThread(id)
	if isNotFound(err) {
		return "", &client.APIError{Status: http.StatusNotFound, Message: fmt.Sprintf("no message or thread %s in this organization", id)}
	}
	if err != nil {
		return "", err
	}
	if !strings.EqualFold(thread.ChannelID, channelID) {
		return "", fmt.Errorf("thread %s is not in channel %s", id, channelID)
	}
	return thread.ID, nil
}

func isNotFound(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusNotFound
}
