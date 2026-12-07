package guardrail

import (
	"bytes"
	"fmt"
	"strings"

	"gopkg.in/yaml.v3"
)

// frontmatter is the frontmatter of a guardrail file, its keys in the order the help lists them.
// The keys of the other type stay out of the file.
type frontmatter struct {
	Type        string   `yaml:"type"`
	Category    string   `yaml:"category"`
	Description string   `yaml:"description,omitempty"`
	GuardType   string   `yaml:"guardType,omitempty"`
	Decision    string   `yaml:"decision,omitempty"`
	Patterns    []string `yaml:"patterns,omitempty"`
	Event       string   `yaml:"event,omitempty"`
	Matcher     string   `yaml:"matcher,omitempty"`
	Script      string   `yaml:"script,omitempty"`
}

// Render gives the bytes of the guardrail file: the frontmatter, then the reason. YAML quotes a
// pattern where it must, such as **/.env, so the file reads back as written.
func Render(g Guardrail) ([]byte, error) {
	var head bytes.Buffer
	encoder := yaml.NewEncoder(&head)
	encoder.SetIndent(2)
	err := encoder.Encode(frontmatter{
		Type: g.Type, Category: g.Category, Description: g.Description,
		GuardType: g.GuardType, Decision: g.Decision, Patterns: g.Patterns,
		Event: g.Event, Matcher: g.Matcher, Script: g.Script,
	})
	if err != nil {
		return nil, fmt.Errorf("write the frontmatter of %s: %w", g.Name, err)
	}
	if err := encoder.Close(); err != nil {
		return nil, fmt.Errorf("write the frontmatter of %s: %w", g.Name, err)
	}
	var file bytes.Buffer
	file.WriteString("---\n")
	file.Write(head.Bytes())
	file.WriteString("---\n\n")
	file.WriteString(strings.TrimSpace(g.Body))
	file.WriteString("\n")
	return file.Bytes(), nil
}
