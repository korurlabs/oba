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

// row is what a lookup compares of one candidate: its id, its key (a channel's slug, a member's
// e-mail; empty when the kind has none), its name, and the label an error shows for it.
type row struct {
	id, key, name, label string
}

// FindSpace picks the space arg names among spaces, the list the caller sees: an id, else the
// exact name, else the name with case ignored.
func FindSpace(spaces []client.ChatSpace, arg string) (client.ChatSpace, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ChatSpace{}, errors.New("a space name or id is required")
	}
	return match("space", "spaces", arg, spaces, true, func(s client.ChatSpace) row {
		return row{id: s.ID, name: s.Name, label: guardrail.OneLine(s.Name)}
	})
}

// ResolveChannelID returns the id of the channel arg names. An id is used as it is, so that a
// direct message channel, which the channel list leaves out, can be named too; the API refuses one
// the caller cannot read. A name is looked up among the channels the caller sees: the exact slug
// (case ignored), else the exact name, else the name with case ignored. The read stays out of
// --json. A "#" before a name, as the chat shows it, is dropped.
func ResolveChannelID(c *client.Client, arg string) (string, error) {
	arg = strings.TrimPrefix(strings.TrimSpace(arg), "#")
	if arg == "" {
		return "", errors.New("a channel name or id is required")
	}
	if userinput.IsID(arg) {
		return arg, nil
	}
	channels, _, err := c.Unrecorded().ListChatChannels()
	if err != nil {
		return "", err
	}
	found, err := match("channel", "channels", arg, channels, true, func(ch client.ChatChannel) row {
		return row{id: ch.ID, key: ch.Slug, name: ch.Name, label: "#" + guardrail.OneLine(ch.Slug)}
	})
	return found.ID, err
}

// ResolveMember returns the user id of the member arg names. An id is used as it is; the API
// refuses one that is no member. Otherwise the e-mail (case ignored), else the exact "first last"
// name, else that name with case ignored. Missing members are not listed: the organization's
// member list is no hint to print in an error. The read stays out of --json.
func ResolveMember(c *client.Client, arg string) (string, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return "", errors.New("a member e-mail, name or user id is required")
	}
	if userinput.IsID(arg) {
		return arg, nil
	}
	members, err := c.Unrecorded().ListChatMembers()
	if err != nil {
		return "", err
	}
	found, err := match("member", "members", arg, members, false, func(m client.ChatUser) row {
		return row{id: m.UserID, key: m.Email, name: strings.TrimSpace(m.FirstName + " " + m.LastName),
			label: personName(m) + " <" + guardrail.OneLine(m.Email) + ">"}
	})
	return found.UserID, err
}

// match picks the one candidate arg names, in the order id, key with case ignored, exact name and
// name with case ignored. The first step with matches decides: one match is the row, several are
// refused with their ids, since a guess could send a message to the wrong place. No match is an
// APIError with 404, exit 2, listing the candidates when listAll is set.
func match[T any](thing, things, arg string, items []T, listAll bool, rowOf func(T) row) (T, error) {
	steps := []func(row) bool{
		func(r row) bool { return userinput.IsID(arg) && strings.EqualFold(r.id, arg) },
		func(r row) bool { return r.key != "" && strings.EqualFold(r.key, arg) },
		func(r row) bool { return r.name == arg },
		func(r row) bool { return strings.EqualFold(r.name, arg) },
	}
	var zero T
	for _, step := range steps {
		var found []T
		var lines []string
		for _, item := range items {
			if r := rowOf(item); step(r) {
				found = append(found, item)
				lines = append(lines, fmt.Sprintf("  %s  %s", r.id, r.label))
			}
		}
		switch len(found) {
		case 0:
			continue
		case 1:
			return found[0], nil
		default:
			return zero, fmt.Errorf("%d %s match %q; pass the id instead:\n%s",
				len(found), things, guardrail.OneLine(arg), strings.Join(lines, "\n"))
		}
	}
	msg := fmt.Sprintf("%s %q not found in this organization", thing, guardrail.OneLine(arg))
	if listAll && len(items) > 0 {
		labels := make([]string, len(items))
		for i, item := range items {
			labels[i] = rowOf(item).label
		}
		msg += fmt.Sprintf(". Available %s: %s", things, strings.Join(labels, ", "))
	}
	return zero, &client.APIError{Status: http.StatusNotFound, Message: msg}
}
