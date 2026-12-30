package guardrail

import (
	"fmt"
	"regexp"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/guardrail"
)

// shellSafe matches an argument a shell reads unchanged, so the printed line needs no quotes.
var shellSafe = regexp.MustCompile(`^[A-Za-z0-9_./~:@%+=,-]+$`)

func runNew(cmd *cobra.Command, args []string) error {
	g, err := fromFlags(args[0])
	if err != nil {
		return err
	}
	path, err := guardrail.Write(newOpts.dir, g)
	if err != nil {
		return err
	}
	w := cmd.OutOrStdout()
	_, _ = fmt.Fprintf(w, "Wrote %s\nPropose it for review with:\n  oba skills propose --from %s %s\n",
		path, shellQuote(newOpts.dir), g.Path())
	return nil
}

// fromFlags builds the guardrail from the name and the flags, turning each enum flag into its
// frontmatter value. A flag of the other type is kept as given, so the check can refuse it.
func fromFlags(name string) (guardrail.Guardrail, error) {
	g := guardrail.Guardrail{
		Name:        name,
		Description: strings.TrimSpace(newOpts.description),
		Body:        newOpts.body,
		Patterns:    newOpts.patterns,
		Matcher:     newOpts.matcher,
		Script:      newOpts.script,
	}
	if strings.TrimSpace(g.Body) == "" {
		g.Body = g.Description
	}
	var err error
	if g.Type, err = guardrail.Value("type", newOpts.guardrailType, guardrail.Types); err != nil {
		return g, err
	}
	if g.Category, err = guardrail.Value("category", newOpts.category, guardrail.Categories); err != nil {
		return g, err
	}
	if g.GuardType, err = optionalValue("guard type", newOpts.guardType, guardrail.GuardTypes); err != nil {
		return g, err
	}
	if g.Decision, err = optionalValue("decision", newOpts.decision, guardrail.Decisions); err != nil {
		return g, err
	}
	if g.Event, err = optionalValue("event", newOpts.event, guardrail.Events); err != nil {
		return g, err
	}
	return g, nil
}

// optionalValue is guardrail.Value for a flag that may be left out.
func optionalValue(key, value string, allowed []string) (string, error) {
	if strings.TrimSpace(value) == "" {
		return "", nil
	}
	return guardrail.Value(key, value, allowed)
}

// shellQuote quotes an argument for a POSIX shell when it needs quotes.
func shellQuote(arg string) string {
	if shellSafe.MatchString(arg) {
		return arg
	}
	return "'" + strings.ReplaceAll(arg, "'", `'\''`) + "'"
}
