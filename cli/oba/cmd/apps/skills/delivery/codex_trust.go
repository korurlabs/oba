package delivery

import (
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"strings"

	"github.com/pelletier/go-toml/v2"

	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
)

// codexTrusted is the trust_level Codex writes for a project the user trusts. Codex loads a
// project's .codex/ hooks and rules only for such a project.
const codexTrusted = "trusted"

// codexConfig is the part of Codex's user config.toml the doctor reads: the trust of each
// project, and the hooks the user approved. Codex keeps both only in the user's own config, so a
// repository cannot trust or approve itself.
type codexConfig struct {
	Projects map[string]codexProject `toml:"projects"`
	Hooks    codexHooks              `toml:"hooks"`
}

type codexProject struct {
	TrustLevel string `toml:"trust_level"`
}

// codexHooks holds the approval of each hook, keyed "<hooks file>:<event>:<group>:<handler>".
type codexHooks struct {
	State map[string]any `toml:"state"`
}

// checkCodexTrust warns when the checkout holds a Codex file Skills generated but Codex would
// ignore it: the project is not trusted, or its hooks are not approved. It warns and never fails,
// because trusting a project is the user's decision.
func (d *doctor) checkCodexTrust() {
	const name = "codex trust"
	root := d.checkout.Root
	hooks := exists(filepath.Join(root, filepath.FromSlash(seed.CodexHooksPath)))
	rules := exists(filepath.Join(root, filepath.FromSlash(seed.CodexRulesPath)))
	if !hooks && !rules {
		d.report.add(scopeCheckout, name, checkSkipped, "the checkout has no Codex hooks or rules file")
		return
	}
	path := filepath.Join(codexHome(d.opts.Home), "config.toml")
	content, err := os.ReadFile(path) // #nosec G304 -- the user's own Codex config, read and never written
	if err != nil && !errors.Is(err, fs.ErrNotExist) {
		d.report.add(scopeCheckout, name, checkWarning, fmt.Sprintf("read %s: %v; whether Codex trusts %s was not checked", path, err, root))
		return
	}
	roots, rootErr := d.codexProjectRoots()
	problems, err := codexTrustProblems(content, roots, hooks)
	switch {
	case err != nil:
		d.report.add(scopeCheckout, name, checkWarning, fmt.Sprintf("%s is not valid TOML (%v); whether Codex trusts %s was not checked", path, err, root))
	case len(problems) > 0:
		detail := strings.Join(problems, "; ")
		if rootErr != nil {
			detail += fmt.Sprintf(" (only %s was looked up: %v)", root, rootErr)
		}
		d.report.add(scopeCheckout, name, checkWarning, detail)
	case hooks:
		d.report.add(scopeCheckout, name, checkOK, "Codex trusts "+roots[0]+" and the user approved its hooks")
	default:
		d.report.add(scopeCheckout, name, checkOK, "Codex trusts "+roots[0])
	}
}

// codexHome is the folder of Codex's user config: $CODEX_HOME, else ~/.codex.
func codexHome(home string) string {
	if dir := os.Getenv("CODEX_HOME"); dir != "" {
		return dir
	}
	return filepath.Join(home, ".codex")
}

// codexProjectRoots are the paths Codex may key the checkout under: the main checkout, whose
// trust and .codex/ a linked worktree takes, then the checkout itself, each also with its links
// resolved. The checkout alone is returned with the error when git cannot name the main checkout.
func (d *doctor) codexProjectRoots() ([]string, error) {
	root := d.checkout.Root
	candidates := []string{root}
	out, err := gitOutput(d.ctx, root, "rev-parse", "--path-format=absolute", "--git-common-dir")
	if err != nil {
		return withResolved(candidates), err
	}
	if common := strings.TrimRight(out, "\r\n"); filepath.Base(common) == ".git" {
		candidates = []string{filepath.Dir(common), root}
	}
	return withResolved(candidates), nil
}

// withResolved adds each path with its links resolved, when that differs, and drops repeats.
func withResolved(paths []string) []string {
	var out []string
	seen := map[string]bool{}
	for _, path := range paths {
		variants := []string{path}
		if resolved, err := filepath.EvalSymlinks(path); err == nil {
			variants = append(variants, resolved)
		}
		for _, variant := range variants {
			if !seen[variant] {
				seen[variant] = true
				out = append(out, variant)
			}
		}
	}
	return out
}

// codexTrustProblems names why Codex would ignore the checkout's Codex files, given the content of
// its user config (nil when there is none) and the paths the project may be keyed under, the
// first of which the messages name: the project is not trusted, or, when hooks is true, no hook
// of its .codex/hooks.json is approved.
func codexTrustProblems(content []byte, roots []string, hooks bool) ([]string, error) {
	var config codexConfig
	if err := toml.Unmarshal(content, &config); err != nil {
		return nil, err
	}
	trusted := false
	approved := false
	for _, root := range roots {
		if project, ok := config.Projects[root]; ok && project.TrustLevel == codexTrusted {
			trusted = true
		}
		prefix := root + "/" + seed.CodexHooksPath + ":"
		for key := range config.Hooks.State {
			if strings.HasPrefix(key, prefix) {
				approved = true
			}
		}
	}
	var problems []string
	if !trusted {
		problems = append(problems, fmt.Sprintf("Codex ignores this repository's hooks and rules until you trust it: start `codex` in %s and accept", roots[0]))
	}
	if hooks && !approved {
		problems = append(problems, "Codex runs no hook of "+seed.CodexHooksPath+" until you approve it: approve the hooks in Codex's startup review")
	}
	return problems, nil
}
