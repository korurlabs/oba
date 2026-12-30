// Package packlookup finds the packs of the organization a command-line value names, for every
// command that sends a pack id.
package packlookup

import (
	"errors"
	"fmt"
	"net/http"
	"sort"
	"strings"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	dojoclient "github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// errEmptyPack refuses a --pack without a value before any call, since it names no pack.
//
// Example: `--pack ""` or `--pack "  "` stops the command with this error and sends nothing.
var errEmptyPack = errors.New("a --pack value is empty; give a pack name or id")

// FindPackForEveryPackFlag turns every --pack value into the id of exactly one pack of the
// organization and returns those ids in the order the flags were given. That order matters: the
// repository composes its packs in it.
//
// Connecting a repository is a write, so a value never picks the first of several packs and
// never matches part of a name. A pack given twice is refused instead of being sent once.
//
// Example: with the packs korur (id k1) and backend-java (id b1),
// `--pack korur --pack Backend-Java` gives ["k1", "b1"], and `--pack korur --pack KORUR` is
// refused because both flags name the pack korur.
func FindPackForEveryPackFlag(organizationPacks []client.Pack, packFlagValues []string) ([]string, error) {
	packIDsInFlagOrder := make([]string, 0, len(packFlagValues))
	packFlagValueByPackID := make(map[string]string, len(packFlagValues))
	for _, packFlagValue := range packFlagValues {
		pack, err := FindPackByIDThenExactNameThenNameIgnoringCase(organizationPacks, packFlagValue)
		if err != nil {
			return nil, err
		}
		if earlierPackFlagValue, alreadyGiven := packFlagValueByPackID[pack.ID]; alreadyGiven {
			return nil, fmt.Errorf("--pack %q and --pack %q name the same pack %s (%s); give each pack once",
				guardrail.OneLine(earlierPackFlagValue), guardrail.OneLine(strings.TrimSpace(packFlagValue)),
				guardrail.OneLine(pack.Name), pack.ID)
		}
		packFlagValueByPackID[pack.ID] = strings.TrimSpace(packFlagValue)
		packIDsInFlagOrder = append(packIDsInFlagOrder, pack.ID)
	}
	return packIDsInFlagOrder, nil
}

// FindPackByIDThenExactNameThenNameIgnoringCase finds the one pack a single --pack value names.
// It tries three steps in this order and stops at the first that matches:
//
//  1. The value looks like an id: the pack with that id. An id the list does not hold is not
//     found; it never falls through to the name steps.
//  2. The pack whose name is exactly the value.
//  3. The pack whose name equals the value with upper and lower case ignored.
//
// A value that matches nothing is not found and exits 2, as the API's 404 would, before anything
// is sent. When step 3 matches several packs the value is refused with their ids, since only the
// id tells them apart.
//
// Example: with the packs korur and backend-java, "backend-java" matches in step 2, "Backend-Java"
// matches in step 3, and "frontend" is not found. With the packs Backend and backend, "BACKEND"
// is refused and the error lists both ids.
func FindPackByIDThenExactNameThenNameIgnoringCase(organizationPacks []client.Pack, packFlagValue string) (client.Pack, error) {
	packFlagValue = strings.TrimSpace(packFlagValue)
	if packFlagValue == "" {
		return client.Pack{}, errEmptyPack
	}
	if userinput.IsID(packFlagValue) {
		for _, pack := range organizationPacks {
			if strings.EqualFold(pack.ID, packFlagValue) {
				return pack, nil
			}
		}
		return client.Pack{}, buildPackNotFoundErrorListingKnownPacks(organizationPacks, packFlagValue)
	}
	for _, pack := range organizationPacks {
		if pack.Name == packFlagValue {
			return pack, nil
		}
	}
	var packsMatchingNameIgnoringCase []client.Pack
	for _, pack := range organizationPacks {
		if strings.EqualFold(pack.Name, packFlagValue) {
			packsMatchingNameIgnoringCase = append(packsMatchingNameIgnoringCase, pack)
		}
	}
	switch len(packsMatchingNameIgnoringCase) {
	case 1:
		return packsMatchingNameIgnoringCase[0], nil
	case 0:
		return client.Pack{}, buildPackNotFoundErrorListingKnownPacks(organizationPacks, packFlagValue)
	default:
		idAndNameLines := make([]string, len(packsMatchingNameIgnoringCase))
		for i, pack := range packsMatchingNameIgnoringCase {
			idAndNameLines[i] = fmt.Sprintf("  %s  %s", pack.ID, guardrail.OneLine(pack.Name))
		}
		return client.Pack{}, fmt.Errorf("%d packs are named %q with case ignored; pass the pack id instead:\n%s",
			len(packsMatchingNameIgnoringCase), guardrail.OneLine(packFlagValue), strings.Join(idAndNameLines, "\n"))
	}
}

// buildPackNotFoundErrorListingKnownPacks builds the error for a --pack value that names no pack
// of the organization. The error is a 404 so the command exits 2, and it lists the names of the
// packs there are, sorted, so the user sees what they could have meant.
//
// Example: `--pack frontend` with the packs korur and backend-java gives
// `pack "frontend" not found in this organization; its packs are: backend-java, korur`, and with
// no packs at all `pack "frontend" not found in this organization; it has no packs yet`.
func buildPackNotFoundErrorListingKnownPacks(organizationPacks []client.Pack, packFlagValue string) error {
	message := fmt.Sprintf("pack %q not found in this organization", guardrail.OneLine(packFlagValue))
	if len(organizationPacks) == 0 {
		message += "; it has no packs yet"
	} else {
		sortedPackNames := make([]string, len(organizationPacks))
		for i, pack := range organizationPacks {
			sortedPackNames[i] = guardrail.OneLine(pack.Name)
		}
		sort.Strings(sortedPackNames)
		message += "; its packs are: " + strings.Join(sortedPackNames, ", ")
	}
	return &dojoclient.APIError{Status: http.StatusNotFound, Message: message}
}
