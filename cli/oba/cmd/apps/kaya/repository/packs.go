package repository

import (
	"errors"
	"fmt"
	"net/http"
	"sort"
	"strings"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/client"
	dojoclient "github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// errEmptyPack refuses a --pack without a value before any call, since it names no pack.
var errEmptyPack = errors.New("a --pack value is empty; give a pack name or id")

// packsNamed resolves each --pack value to exactly one pack of the organization and returns the
// pack ids in the order the flags gave them, the order the repository composes them in. A connect
// is a write, so a value never picks the first of several packs or a partial match, and a pack
// named twice is refused rather than silently sent once.
func packsNamed(packs []client.Pack, refs []string) ([]string, error) {
	ids := make([]string, 0, len(refs))
	givenAs := make(map[string]string, len(refs))
	for _, ref := range refs {
		pack, err := packNamed(packs, ref)
		if err != nil {
			return nil, err
		}
		if earlier, seen := givenAs[pack.ID]; seen {
			return nil, fmt.Errorf("--pack %q and --pack %q name the same pack %s (%s); give each pack once",
				guardrail.OneLine(earlier), guardrail.OneLine(strings.TrimSpace(ref)), guardrail.OneLine(pack.Name), pack.ID)
		}
		givenAs[pack.ID] = strings.TrimSpace(ref)
		ids = append(ids, pack.ID)
	}
	return ids, nil
}

// packNamed finds the pack ref names: an id; else the pack with exactly that name; else the one
// whose name matches with case ignored. An id or a name the list does not hold belongs to no pack
// of this organization and exits 2, as the API's 404 would, before anything is sent. Several
// case-ignored matches are refused with their ids, since only the id tells them apart.
func packNamed(packs []client.Pack, ref string) (client.Pack, error) {
	ref = strings.TrimSpace(ref)
	if ref == "" {
		return client.Pack{}, errEmptyPack
	}
	if userinput.IsID(ref) {
		for _, pack := range packs {
			if strings.EqualFold(pack.ID, ref) {
				return pack, nil
			}
		}
		return client.Pack{}, packNotFound(packs, ref)
	}
	for _, pack := range packs {
		if pack.Name == ref {
			return pack, nil
		}
	}
	var matches []client.Pack
	for _, pack := range packs {
		if strings.EqualFold(pack.Name, ref) {
			matches = append(matches, pack)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.Pack{}, packNotFound(packs, ref)
	default:
		lines := make([]string, len(matches))
		for i, pack := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", pack.ID, guardrail.OneLine(pack.Name))
		}
		return client.Pack{}, fmt.Errorf("%d packs are named %q with case ignored; pass the pack id instead:\n%s",
			len(matches), guardrail.OneLine(ref), strings.Join(lines, "\n"))
	}
}

// packNotFound is the refusal of a pack the organization does not have. It is a 404 so the command
// exits 2, and it lists the pack names there are, so the user sees what they could have meant.
func packNotFound(packs []client.Pack, ref string) error {
	message := fmt.Sprintf("pack %q not found in this organization", guardrail.OneLine(ref))
	if len(packs) == 0 {
		message += "; it has no packs yet"
	} else {
		names := make([]string, len(packs))
		for i, pack := range packs {
			names[i] = guardrail.OneLine(pack.Name)
		}
		sort.Strings(names)
		message += "; its packs are: " + strings.Join(names, ", ")
	}
	return &dojoclient.APIError{Status: http.StatusNotFound, Message: message}
}
