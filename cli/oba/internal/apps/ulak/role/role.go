// Package role checks the organization role a user gives to an Ulak command before anything is
// sent, so that invite create and member role refuse unknown values with the same message.
package role

import (
	"fmt"
	"strings"
)

// invitable are the roles an invitation may give. OWNER is left out: an invitation never makes
// an owner, so the CLI refuses it before a call instead of letting the API answer.
var invitable = []string{"ADMIN", "MEMBER", "GUEST"}

// memberRoles are the roles a member's role may change to. OWNER is among them: an owner makes
// another member an owner by promotion, and the API refuses it to anyone below OWNER.
var memberRoles = []string{"OWNER", "ADMIN", "MEMBER", "GUEST"}

// ParseRole returns given as one of ADMIN, MEMBER and GUEST, the roles an invitation gives, case
// and surrounding spaces ignored, or an error naming the allowed roles.
func ParseRole(given string) (string, error) {
	return parse(given, invitable)
}

// ParseMemberRole returns given as one of OWNER, ADMIN, MEMBER and GUEST, the roles a member's
// role may change to, case and surrounding spaces ignored, or an error naming the allowed roles.
func ParseMemberRole(given string) (string, error) {
	return parse(given, memberRoles)
}

func parse(given string, allowed []string) (string, error) {
	upper := strings.ToUpper(strings.TrimSpace(given))
	for _, r := range allowed {
		if upper == r {
			return r, nil
		}
	}
	return "", fmt.Errorf("unknown role %q; allowed: %s", given, strings.Join(allowed, ", "))
}
