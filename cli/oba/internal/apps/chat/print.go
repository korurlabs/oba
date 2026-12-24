package chat

import (
	"fmt"
	"io"
	"regexp"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// mentionToken is the stored form of a user mention, <@userId>.
var mentionToken = regexp.MustCompile(`<@([0-9a-fA-F-]{36})>`)

// PrintSpaces writes the spaces as a NAME, MEMBER, MEMBERS, ID table. Names are typed by users,
// so each passes through guardrail.OneLine.
func PrintSpaces(out io.Writer, spaces []Space) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "NAME\tMEMBER\tMEMBERS\tID")
	for _, s := range spaces {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%d\t%s\n", guardrail.OneLine(s.Name), yesNo(s.Member), s.MemberCount, s.ID)
	}
	return w.Flush()
}

// PrintChannels writes the channels as a NAME, SPACE, TYPE, TOPIC, ID table. spaceNames maps a
// space id to its name; a channel without a space shows "-", and one whose space the caller does not
// see shows the space's id.
func PrintChannels(out io.Writer, channels []Channel, spaceNames map[string]string) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "NAME\tSPACE\tTYPE\tTOPIC\tID")
	for _, ch := range channels {
		space := "-"
		if ch.SpaceID != "" {
			space = ch.SpaceID
			if name := guardrail.OneLine(spaceNames[ch.SpaceID]); name != "" {
				space = name
			}
		}
		_, _ = fmt.Fprintf(w, "#%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(ch.Slug), space, guardrail.OneLine(ch.Type),
			guardrail.OneLine(ch.Topic), ch.ID)
	}
	return w.Flush()
}

// PrintMessages writes each message, oldest first, as a line with its time in the viewer's zone,
// its author and its id, then its text indented by two spaces with mentions shown as @name.
// Message text is typed by users, so it is sanitized; its line breaks are kept.
func PrintMessages(out io.Writer, page MessagePage) {
	if len(page.Items) == 0 {
		_, _ = fmt.Fprintln(out, "No messages.")
		return
	}
	if page.HasOlder {
		_, _ = fmt.Fprintln(out, "(older messages not shown; raise --limit, at most "+strconv.Itoa(MaxLimit)+")")
	}
	for _, m := range page.Items {
		author := "(deleted)"
		if m.Author != nil {
			author = m.Author.Name()
		}
		_, _ = fmt.Fprintf(out, "%s  %s  %s\n", dates.FormatInstant(m.CreatedAt), author, m.ID)
		text := guardrail.Sanitize(withNames(m.Content, m.Users))
		for _, line := range strings.Split(strings.TrimSpace(text), "\n") {
			if line != "" {
				_, _ = fmt.Fprintf(out, "  %s\n", line)
			}
		}
		if len(m.Attachments) > 0 {
			_, _ = fmt.Fprintf(out, "  [%d files]\n", len(m.Attachments))
		}
		if m.Thread != nil {
			_, _ = fmt.Fprintf(out, "  [thread: %d messages; oba chat read <channel> --thread %s]\n", m.Thread.MessageCount, m.ID)
		}
	}
}

// withNames replaces each <@userId> token with @ and the user's name from users, the map the API
// sends with the message; a user it does not name keeps the token.
func withNames(content string, users map[string]Member) string {
	return mentionToken.ReplaceAllStringFunc(content, func(token string) string {
		if u, ok := users[strings.ToLower(token[2:len(token)-1])]; ok {
			return "@" + u.Name()
		}
		return token
	})
}

func yesNo(b bool) string {
	if b {
		return "yes"
	}
	return "no"
}
