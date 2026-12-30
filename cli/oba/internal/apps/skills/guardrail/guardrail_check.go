package guardrail

import (
	"errors"
	"fmt"
	"regexp"
	"slices"
	"strings"
)

const (
	descriptionMax = 4000
	bodyMax        = 4000
)

// namePattern is the file name without .md: lower case letters, digits and hyphens.
var namePattern = regexp.MustCompile(`^[a-z0-9][a-z0-9-]{0,59}$`)

// Check refuses a guardrail Skills would refuse when it is proposed, so that nothing is written that
// the review could not take.
func Check(g Guardrail) error {
	if !namePattern.MatchString(g.Name) {
		return fmt.Errorf("the name %q must be 1 to 60 lower case letters, digits and hyphens, "+
			"starting with a letter or digit, such as protect-secrets", g.Name)
	}
	if err := checkEnum("type", g.Type, Types); err != nil {
		return err
	}
	if err := checkEnum("category", g.Category, Categories); err != nil {
		return err
	}
	if size := length(g.Description); size > descriptionMax {
		return fmt.Errorf("the description has %d characters; Skills takes at most %d", size, descriptionMax)
	}
	body := strings.TrimSpace(g.Body)
	if body == "" {
		return errors.New("the reason is empty; pass --body, or --description, which then is the reason too")
	}
	if size := length(body); size > bodyMax {
		return fmt.Errorf("the reason has %d characters; Skills takes at most %d", size, bodyMax)
	}
	if g.Type == TypeHook {
		return checkHook(g)
	}
	return checkPermission(g)
}

func checkPermission(g Guardrail) error {
	if g.Event != "" || g.Matcher != "" || g.Script != "" {
		return errors.New("--event, --matcher and --script belong to a HOOK guardrail; pass --type HOOK or leave them out")
	}
	if g.GuardType == "" {
		return fmt.Errorf("a PERMISSION guardrail needs --guard-type, one of %s", strings.Join(GuardTypes, ", "))
	}
	if err := checkEnum("guard type", g.GuardType, GuardTypes); err != nil {
		return err
	}
	if g.Decision == "" {
		return fmt.Errorf("a PERMISSION guardrail needs --decision, one of %s", strings.Join(Decisions, ", "))
	}
	if err := checkEnum("decision", g.Decision, Decisions); err != nil {
		return err
	}
	return CheckPatterns(g.GuardType, g.Patterns)
}

func checkHook(g Guardrail) error {
	if g.GuardType != "" || g.Decision != "" || len(g.Patterns) > 0 {
		return errors.New("--guard-type, --decision and --pattern belong to a PERMISSION guardrail; " +
			"a HOOK takes --event, --matcher and --script")
	}
	if g.Event == "" {
		return fmt.Errorf("a HOOK guardrail needs --event, one of %s", strings.Join(Events, ", "))
	}
	if err := checkEnum("event", g.Event, Events); err != nil {
		return err
	}
	if err := CheckMatcher(g.Matcher); err != nil {
		return err
	}
	return CheckScript(g.Script)
}

func checkEnum(key, value string, allowed []string) error {
	if !slices.Contains(allowed, value) {
		return fmt.Errorf("the %s %q is not one of %s", key, value, strings.Join(allowed, ", "))
	}
	return nil
}
