package chat

import (
	"bufio"
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/chat"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const (
	defaultLimit = 20
	textHelp     = "The text is the argument, else stdin, so a longer message can be piped in:\n\n" +
		"  oba chat %s <<'EOF'\n  Line one\n  Line two\n  EOF"
)

func newReadCmd() *cobra.Command {
	var limit int
	var thread string
	cmd := &cobra.Command{
		Use:   "read <channel>",
		Short: "Print the newest messages of a channel or a thread, oldest first",
		Long: "Prints the newest messages of the channel, oldest first, each with its time, author and id. " +
			"--thread <messageId> reads the thread started on that message (or the thread it is in) instead; " +
			"a thread id works too, for the thread of a deleted message. " +
			"With --json the API's page: items, hasOlder and hasNewer.\n\n" +
			"  oba chat read general --limit 10\n  oba chat read general --thread <messageId>",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runRead(cmd, args[0], thread, limit)
		},
	}
	cmd.Flags().IntVar(&limit, "limit", defaultLimit, fmt.Sprintf("number of messages, 1 to %d", client.ChatMaxLimit))
	cmd.Flags().StringVar(&thread, "thread", "", "id of the message whose thread to read, or of the thread")
	return cmd
}

func newSendCmd() *cobra.Command {
	var thread string
	cmd := &cobra.Command{
		Use:   "send <channel> [text]",
		Short: "Send a message to a channel or one of its threads",
		Long: "Sends a message to the channel. --thread <messageId> replies in the thread started on that " +
			"message, starting it when there is none, or in the thread the message is in. " +
			fmt.Sprintf(textHelp, "send general") + "\n\nWith --json the sent message.",
		Args: cobra.RangeArgs(1, 2),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runSend(cmd, args, thread)
		},
	}
	cmd.Flags().StringVar(&thread, "thread", "", "id of the message whose thread to reply in, or of the thread")
	return cmd
}

func newDMCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "dm <user> [text]",
		Short: "Send a direct message to a member",
		Long: "Sends a direct message to the member named by e-mail, exact \"first last\" name or user id, " +
			"opening the conversation the first time. Read it afterwards with 'oba chat read <channelId>', " +
			"the channelId of the sent message. " + fmt.Sprintf(textHelp, "dm ada@example.com") +
			"\n\nWith --json the sent message.",
		Args: cobra.RangeArgs(1, 2),
		RunE: runDM,
	}
}

func runRead(cmd *cobra.Command, channelRef, thread string, limit int) error {
	if limit < 1 || limit > client.ChatMaxLimit {
		return fmt.Errorf("--limit must be 1 to %d", client.ChatMaxLimit)
	}
	c, channelID, err := resolveChannel(channelRef)
	if err != nil {
		return err
	}
	threadID := ""
	if cmd.Flags().Changed("thread") {
		if threadID, err = chat.ThreadOf(c, channelID, thread, false); err != nil {
			return err
		}
	}
	page, err := c.ListChatMessages(channelID, threadID, limit)
	if err != nil {
		return err
	}
	chat.PrintMessages(cmd.OutOrStdout(), page)
	return nil
}

func runSend(cmd *cobra.Command, args []string, thread string) error {
	text, err := messageText(cmd, args)
	if err != nil {
		return err
	}
	c, channelID, err := resolveChannel(args[0])
	if err != nil {
		return err
	}
	threadID := ""
	if cmd.Flags().Changed("thread") {
		if threadID, err = chat.ThreadOf(c, channelID, thread, true); err != nil {
			return err
		}
	}
	sent, err := c.SendChatMessage(channelID, threadID, text)
	if err != nil {
		return err
	}
	where := "channel " + channelID
	if threadID != "" {
		where = "thread " + threadID
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Sent message %s to %s\n", sent.ID, where)
	return nil
}

func runDM(cmd *cobra.Command, args []string) error {
	text, err := messageText(cmd, args)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	userID, err := chat.ResolveMember(c, args[0])
	if err != nil {
		return err
	}
	direct, err := c.Unrecorded().OpenChatDirect(userID)
	if err != nil {
		return err
	}
	sent, err := c.SendChatMessage(direct.ID, "", text)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Sent message %s to user %s (channel %s)\n", sent.ID, userID, direct.ID)
	return nil
}

func resolveChannel(ref string) (*client.Client, string, error) {
	c, err := session.OrganizationClient()
	if err != nil {
		return nil, "", err
	}
	channelID, err := chat.ResolveChannelID(c, ref)
	return c, channelID, err
}

// messageText is the second argument, else stdin. It is read before any call, so that a message
// without text sends nothing. A terminal on stdin means nothing was piped in, so the command fails
// at once instead of waiting for typed input.
func messageText(cmd *cobra.Command, args []string) (string, error) {
	text := ""
	if len(args) == 2 {
		text = strings.TrimSpace(args[1])
	} else if stdinIsTerminal() {
		return "", errors.New("no text: pass it as an argument or on stdin")
	} else {
		read, err := terminal.ReadText(bufio.NewReader(cmd.InOrStdin()))
		if err != nil {
			return "", err
		}
		text = read
	}
	if text == "" {
		return "", errors.New("the message is empty")
	}
	return text, nil
}
