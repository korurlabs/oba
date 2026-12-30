// Package guardrail holds what oba skills guardrail new decides locally: the values a guardrail file
// may hold, the checks Skills repeats when the file is proposed, and the file it writes.
package guardrail

// Dir is where a guardrail lives in a repository, and so below the directory new writes into.
const Dir = ".agents/rules/guardrails"

// The two types of guardrail: a permission decision on provider-neutral patterns, or a hook script.
const (
	TypePermission = "PERMISSION"
	TypeHook       = "HOOK"
)

// The guard types of a PERMISSION guardrail: what each of its patterns names.
const (
	GuardCommand = "COMMAND"
	GuardFile    = "FILE"
	GuardDomain  = "DOMAIN"
)

// Guardrail is the content of one guardrail file. Enum values are upper case, as the frontmatter
// holds them; the fields of the other type stay empty.
type Guardrail struct {
	Name        string
	Type        string
	Category    string
	Description string
	// Body is the reason under the frontmatter, which Claude Code loads in every session.
	Body string

	GuardType string
	Decision  string
	Patterns  []string

	Event   string
	Matcher string
	Script  string
}

// Path is the guardrail's path in a repository, with forward slashes.
func (g Guardrail) Path() string {
	return Dir + "/" + g.Name + ".md"
}
