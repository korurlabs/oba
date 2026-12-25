// Package chat reads and sends the messages of Korur Chat: the exact lookup of a space, channel or
// member, the thread of a message, and the tables and messages as printed.
package chat

import (
	"cmp"
	"fmt"
	"io"
	"regexp"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// mentionToken is a stored mention: <@userId>, <@everyone>, <@here>, <#ticket:ticketId> or the older
// <#ticketId>. A token inside code is plain text, so fencedCode and inlineCode are left out first.
var (
	mentionToken = regexp.MustCompile(`<@(everyone|here|[0-9a-fA-F-]{36})>|<#(?:ticket:)?([0-9a-fA-F-]{36})>`)
	fencedCode   = regexp.MustCompile("(?s)```.*?(?:```|\\z)")
	inlineCode   = regexp.MustCompile("`[^`\n]+`")
)

// PrintSpaces writes the spaces as a NAME, MEMBER, MEMBERS, ID table. Names are typed by users,
// so each passes through guardrail.OneLine.
func PrintSpaces(out io.Writer, spaces []client.ChatSpace) error {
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
func PrintChannels(out io.Writer, channels []client.ChatChannel, spaceNames map[string]string) error {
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
// its author and its id, then its body (see messageBody) indented by two spaces with mentions shown
// as @name and tickets by key and title.
// Message text is typed by users, so it is sanitized; its line breaks are kept.
func PrintMessages(out io.Writer, page client.ChatMessagePage) {
	if len(page.Items) == 0 {
		_, _ = fmt.Fprintln(out, "No messages.")
		return
	}
	if page.HasOlder {
		_, _ = fmt.Fprintln(out, "(older messages not shown; raise --limit, at most "+strconv.Itoa(client.ChatMaxLimit)+")")
	}
	for _, m := range page.Items {
		author := "(deleted)"
		if m.Author != nil {
			author = personName(*m.Author)
		}
		_, _ = fmt.Fprintf(out, "%s  %s  %s\n", dates.FormatInstant(m.CreatedAt), author, m.ID)
		text := guardrail.Sanitize(withNames(messageBody(m), m))
		for _, line := range strings.Split(strings.TrimSpace(text), "\n") {
			if line != "" {
				_, _ = fmt.Fprintf(out, "  %s\n", line)
			}
		}
		if len(m.Attachments) > 0 {
			_, _ = fmt.Fprintf(out, "  [%d files]\n", len(m.Attachments))
		}
		if m.Thread != nil {
			// A deleted message can no longer be looked up, so its thread is named by its own id.
			ref := m.ID
			if m.Author == nil {
				ref = m.Thread.ThreadID
			}
			_, _ = fmt.Fprintf(out, "  [thread: %d messages; oba chat read <channel> --thread %s]\n", m.Thread.MessageCount, ref)
		}
	}
}

// messageBody is what a message says: its text, or for a message that carries none the plain text
// of the daily update or pull request it stands for, or the change a system message records. A card
// the reader cannot see, and a message of a kind this version does not know, is named instead, so
// that no message is printed as if it were blank.
func messageBody(m client.ChatMessage) string {
	switch {
	case m.Author == nil:
		return ""
	case m.SystemEvent != "":
		return "[" + systemText(m) + "]"
	case m.DailyUpdate != nil && m.DailyUpdate.SummaryText != "":
		return m.DailyUpdate.SummaryText
	case m.PullRequestShare != nil && m.PullRequestShare.SummaryText != "":
		return m.PullRequestShare.SummaryText
	case strings.TrimSpace(m.Content) != "":
		return m.Content
	case m.DailyUpdateID != "":
		return "[daily update, not visible to you]"
	case m.PullRequestShareID != "":
		return "[pull request share, deleted]"
	case len(m.Attachments) == 0:
		return "[no text; --json shows the whole message]"
	}
	return ""
}

// systemText says what a system message of a group chat records; its author made the change.
func systemText(m client.ChatMessage) string {
	names := make([]string, len(m.SystemUserIDs))
	for i, id := range m.SystemUserIDs {
		names[i] = personName(m.Users[id])
	}
	people := strings.Join(names, ", ")
	switch m.SystemEvent {
	case "GROUP_CREATED":
		return "created the group with " + people
	case "MEMBERS_ADDED":
		return "added " + people
	case "MEMBER_REMOVED":
		return "removed " + people
	case "MEMBER_LEFT":
		return "left the group"
	case "GROUP_RENAMED":
		if m.Content == "" {
			return "removed the group's name"
		}
		return "renamed the group to " + m.Content
	case "OWNER_CHANGED":
		return "left the group to " + people + ", its new owner"
	}
	return m.SystemEvent
}

// withNames replaces each mention token outside code with what a reader sees, from the users and the
// ticket keys and titles the API sends with the message.
func withNames(content string, m client.ChatMessage) string {
	tickets := make(map[string]string, len(m.TicketRefs))
	for _, ref := range m.TicketRefs {
		tickets[strings.ToLower(ref.TicketID)] = guardrail.OneLine(ref.TicketKey + " " + ref.TicketTitle)
	}
	blank := func(code string) string { return strings.Repeat(" ", len(code)) }
	masked := inlineCode.ReplaceAllStringFunc(fencedCode.ReplaceAllStringFunc(content, blank), blank)
	var b strings.Builder
	end := 0
	for _, at := range mentionToken.FindAllStringSubmatchIndex(masked, -1) {
		b.WriteString(content[end:at[0]])
		end = at[1]
		if at[2] < 0 {
			b.WriteString(cmp.Or(tickets[strings.ToLower(content[at[4]:at[5]])], "#unknown ticket"))
			continue
		}
		target := content[at[2]:at[3]]
		if target != "everyone" && target != "here" {
			user := m.Users[strings.ToLower(target)]
			target = "unknown member"
			if user.Member {
				target = personName(user)
			}
		}
		b.WriteString("@" + target)
	}
	return b.String() + content[end:]
}

// personName is the user's name, else the e-mail; an account that is gone has neither.
func personName(u client.ChatUser) string {
	return cmp.Or(guardrail.PersonName(u.FirstName, u.LastName, u.Email), "unknown member")
}

func yesNo(b bool) string {
	if b {
		return "yes"
	}
	return "no"
}
