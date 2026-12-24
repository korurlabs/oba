// Package chat builds the oba chat command: list the spaces and channels of Korur Chat and read the
// messages of a channel or a thread.
package chat

import (
	"github.com/spf13/cobra"
)

const chatHelp = `Chat is the chat of the current organization (the one 'oba org use' chose): spaces hold
channels, and a message can start a thread.

A channel is named by its id, its slug as the channel list shows it (#general or general), or its
exact name. A name that matches no channel is refused with the channels you see, and one that
matches several with their ids.

  oba chat channel list
  oba chat read general --limit 10`

// NewCmd builds the oba chat command with space, channel and read.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "chat",
		Short: "Chat: read the messages of your organization's channels",
		Long:  chatHelp,
	}
	cmd.AddCommand(newSpaceCmd(), newChannelCmd(), newReadCmd())
	return cmd
}
