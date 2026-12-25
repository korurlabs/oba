package chat

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/chat"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const defaultLimit = 20

func newReadCmd() *cobra.Command {
	var limit int
	cmd := &cobra.Command{
		Use:   "read <channel>",
		Short: "Print the newest messages of a channel, oldest first",
		Long: "Prints the newest messages of the channel, oldest first, each with its time, author and id. " +
			"With --json the API's page: items, hasOlder and hasNewer.\n\n" +
			"  oba chat read general --limit 10",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runRead(cmd, args[0], limit)
		},
	}
	cmd.Flags().IntVar(&limit, "limit", defaultLimit, fmt.Sprintf("number of messages, 1 to %d", client.ChatMaxLimit))
	return cmd
}

func runRead(cmd *cobra.Command, channelRef string, limit int) error {
	if limit < 1 || limit > client.ChatMaxLimit {
		return fmt.Errorf("--limit must be 1 to %d", client.ChatMaxLimit)
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	channelID, err := chat.ResolveChannelID(c, channelRef)
	if err != nil {
		return err
	}
	page, err := c.ListChatMessages(channelID, limit)
	if err != nil {
		return err
	}
	chat.PrintMessages(cmd.OutOrStdout(), page)
	return nil
}
