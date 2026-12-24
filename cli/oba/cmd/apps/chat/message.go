package chat

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/chat"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const defaultLimit = 20

func newReadCmd() *cobra.Command {
	var limit int
	var thread string
	cmd := &cobra.Command{
		Use:   "read <channel>",
		Short: "Print the newest messages of a channel or a thread, oldest first",
		Long: "Prints the newest messages of the channel, oldest first, each with its time, author and id. " +
			"--thread <messageId> reads the thread started on that message (or the thread it is in) instead. " +
			"With --json the API's page: items, hasOlder and hasNewer.\n\n" +
			"  oba chat read general --limit 10\n  oba chat read general --thread <messageId>",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runRead(cmd, args[0], thread, limit)
		},
	}
	cmd.Flags().IntVar(&limit, "limit", defaultLimit, fmt.Sprintf("number of messages, 1 to %d", chat.MaxLimit))
	cmd.Flags().StringVar(&thread, "thread", "", "id of the message whose thread to read")
	return cmd
}

func runRead(cmd *cobra.Command, channelRef, thread string, limit int) error {
	if limit < 1 || limit > chat.MaxLimit {
		return fmt.Errorf("--limit must be 1 to %d", chat.MaxLimit)
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	channelID, err := chat.ResolveChannelID(c, channelRef)
	if err != nil {
		return err
	}
	threadID := ""
	if cmd.Flags().Changed("thread") {
		if threadID, err = chat.ThreadOf(c, channelID, thread); err != nil {
			return err
		}
	}
	page, err := chat.ListMessages(c, channelID, threadID, limit)
	if err != nil {
		return err
	}
	chat.PrintMessages(cmd.OutOrStdout(), page)
	return nil
}
