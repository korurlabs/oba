package chat

import (
	"encoding/json"
	"errors"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/chat"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newSpaceCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "space",
		Short: "List the spaces of the chat",
	}
	cmd.AddCommand(&cobra.Command{
		Use:   "list",
		Short: "List the spaces you see, in the organization's order",
		Long: "Lists the spaces you read; an owner or admin sees every space, with MEMBER no where they do " +
			"not read it. With --json the API's spaces.",
		Args: cobra.NoArgs,
		RunE: runSpaceList,
	})
	return cmd
}

func newChannelCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "channel",
		Short: "List the channels of the chat",
	}
	var space string
	listCmd := &cobra.Command{
		Use:   "list",
		Short: "List the channels you see, optionally of one space",
		Long: "Lists the channels you see with their space and id. --space keeps the channels of one space, " +
			"named by id or exact name. With --json the API's channels, filtered the same way.",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runChannelList(cmd, space)
		},
	}
	listCmd.Flags().StringVar(&space, "space", "", "only the channels of this space (name or id)")
	cmd.AddCommand(listCmd)
	return cmd
}

func runSpaceList(cmd *cobra.Command, _ []string) error {
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	spaces, err := c.ListChatSpaces()
	if err != nil {
		return err
	}
	return chat.PrintSpaces(cmd.OutOrStdout(), spaces)
}

// runChannelList reads the spaces for their names and the space filter, then the channels. Both
// reads stay out of --json, which gets the channels kept, as the API sent them.
func runChannelList(cmd *cobra.Command, spaceRef string) error {
	bySpace := cmd.Flags().Changed("space")
	if bySpace && strings.TrimSpace(spaceRef) == "" {
		return errors.New("--space needs a space name or id")
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	lookup := c.Unrecorded()
	spaces, err := lookup.ListChatSpaces()
	if err != nil {
		return err
	}
	spaceID := ""
	if bySpace {
		space, err := chat.FindSpace(spaces, spaceRef)
		if err != nil {
			return err
		}
		spaceID = space.ID
	}
	names := make(map[string]string, len(spaces))
	for _, s := range spaces {
		names[s.ID] = s.Name
	}
	channels, raw, err := lookup.ListChatChannels()
	if err != nil {
		return err
	}
	kept := make([]client.ChatChannel, 0, len(channels))
	keptRaw := make([]json.RawMessage, 0, len(raw))
	for i, ch := range channels {
		if !bySpace || strings.EqualFold(ch.SpaceID, spaceID) {
			kept = append(kept, ch)
			keptRaw = append(keptRaw, raw[i])
		}
	}
	jsonresult.SetList(keptRaw)
	return chat.PrintChannels(cmd.OutOrStdout(), kept, names)
}
