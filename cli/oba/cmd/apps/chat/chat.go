// Package chat builds the oba chat command: list the spaces and channels of Korur Chat, read the
// messages of a channel or a thread, and send a message to a channel, a thread or a member.
package chat

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const chatHelp = `Chat is the chat of the current organization (the one 'oba org use' chose): spaces hold
channels, a message can start a thread, and members write each other direct messages.

A channel is named by its id, its slug as the channel list shows it (#general or general), or its
exact name; a member by user id, e-mail or exact "first last" name. A name that matches no row, or
several, is refused before anything is sent. The error lists the channels you see, or the ids of
the rows that match.

  oba chat channel list
  oba chat read general --limit 10
  oba chat send general "Release is out"
  oba chat dm ada@example.com "Can you review?"`

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds the oba chat command with space, channel, read, send and dm.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "chat",
		Short: "Chat: read and send the messages of your organization's channels and direct messages",
		Long:  chatHelp,
	}
	cmd.AddCommand(newSpaceCmd(), newChannelCmd(), newReadCmd(), newSendCmd(), newDMCmd())
	return cmd
}
