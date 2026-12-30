package install

import (
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"os/exec"
	"path/filepath"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonedit"
)

// The kaya command group is renamed skills. An install under the former name left git hooks, a
// shell block, a launcher link, a managed drop-in and a cloud marker folder that call or name
// oba kaya, which stops existing with the rename: git would then refuse every commit and Claude
// Code would run hooks that fail. Install removes them once, after it has put the skills ones in
// place, and doctor names those it finds.

// KayaLaunchName is the launcher link an install under the former kaya name created.
const KayaLaunchName = "oba-kaya-launch"

// KayaEtcDir is the folder of the cloud marker under the former kaya name.
const KayaEtcDir = "/etc/oba-kaya"

// Leftover is one thing an install under the former kaya name left on the machine.
type Leftover struct {
	// Description names it for the user.
	Description string
	// remove removes it as the user; nil when only root can.
	remove func() error
	// keptBy says, from the content of the VS Code user settings (nil when the file does not
	// exist), what the user does first while something still uses it; "" when nothing does. nil
	// for a leftover the settings never keep.
	keptBy func(vscodeSettings []byte) string
	// rootStep is the sudo line that removes it when the user cannot.
	rootStep string
}

// FindLeftovers lists what an install under the former kaya name left, besides its shell block,
// which Build rewrites with the rc file (see KayaShellBlocks). It writes nothing.
func FindLeftovers(opts Options) ([]Leftover, error) {
	var leftovers []Leftover
	if git, err := exec.LookPath("git"); err == nil {
		for _, event := range GitHookEvents {
			section := "hook.kaya-" + event
			found := false
			for _, key := range []string{section + ".command", section + ".event"} {
				values, err := globalGitValues(opts, git, key)
				if err != nil {
					return nil, err
				}
				found = found || len(values) > 0
			}
			if !found {
				continue
			}
			leftovers = append(leftovers, Leftover{
				Description: "the git hook " + section + " in the global git config, which runs oba kaya git-hook",
				remove: func() error {
					_, err := runGit(opts, git, "config", "--global", "--remove-section", section)
					return err
				},
			})
		}
	}
	for _, path := range kayaLaunchLinks(opts) {
		keptBy := func(vscodeSettings []byte) string { return kayaLaunchLinkKeptBy(opts, path, vscodeSettings) }
		leftovers = append(leftovers, Leftover{
			Description: "the launcher link " + path,
			remove:      func() error { return removeKayaLaunchLink(opts, path, keptBy) },
			keptBy:      keptBy,
			rootStep:    "sudo /bin/rm -f " + shellQuote(path),
		})
	}
	if opts.ManagedDir != "" {
		path := filepath.Join(opts.ManagedDir, KayaDropInName)
		if _, err := os.Lstat(path); err == nil {
			leftovers = append(leftovers, Leftover{
				Description: "the managed drop-in " + path + ", which runs oba kaya hook beside " + DropInName +
					" (once oba skills install --managed has installed that one)",
				rootStep: RemoveKayaDropInStep(opts.ManagedDir),
			})
		} else if !errors.Is(err, fs.ErrNotExist) {
			return nil, fmt.Errorf("check %s: %w", path, err)
		}
	}
	if opts.KayaEtcDir != "" {
		dir := opts.KayaEtcDir
		if _, err := os.Lstat(dir); err == nil {
			leftovers = append(leftovers, Leftover{
				Description: "the folder " + dir,
				remove:      func() error { return os.RemoveAll(dir) },
				rootStep:    "sudo /bin/rm -rf " + shellQuote(dir),
			})
		} else if !errors.Is(err, fs.ErrNotExist) {
			return nil, fmt.Errorf("check %s: %w", dir, err)
		}
	}
	return leftovers, nil
}

// kayaLaunchLinks are the launcher links of the former name: the one install created and the one
// on PATH, which Homebrew or install.sh created. Only a symlink counts, so a file of the user's
// own under that name is never removed.
func kayaLaunchLinks(opts Options) []string {
	candidates := []string{filepath.Join(opts.Home, ".local", "share", "oba", "bin", KayaLaunchName)}
	if path, err := exec.LookPath(KayaLaunchName); err == nil {
		if abs, err := filepath.Abs(path); err == nil && abs != candidates[0] {
			candidates = append(candidates, abs)
		}
	}
	var links []string
	for _, path := range candidates {
		if info, err := os.Lstat(path); err == nil && info.Mode()&fs.ModeSymlink != 0 {
			links = append(links, path)
		}
	}
	return links
}

// keptLeftover is the refusal to remove a leftover that something still uses; step says what the
// user does first.
type keptLeftover struct {
	step string
}

func (k keptLeftover) Error() string { return k.step }

// removeKayaLaunchLink removes a launcher link of the former name unless VS Code still starts
// Claude Code through one: the extension would then fail to start it. It runs after the plan is
// applied, so the settings it reads are the ones VS Code will use.
func removeKayaLaunchLink(opts Options, link string, keptBy func([]byte) string) error {
	content, err := readOptional(VSCodeSettingsPath(opts))
	if err != nil {
		return err
	}
	if step := keptBy(content); step != "" {
		return keptLeftover{step: step}
	}
	return os.Remove(link)
}

// kayaLaunchLinkKeptBy is what the user does before the launcher link goes while the VS Code
// settings in vscodeSettings still start Claude Code through a launcher of the former name, and
// "" when they do not. VS Code names such a link when install could not rewrite its settings, a
// file with comments or trailing commas, so the user points the setting at the new launcher by
// hand first. A file that is not plain JSON counts as naming it when it mentions that name at all,
// since its setting cannot be read reliably.
func kayaLaunchLinkKeptBy(opts Options, link string, vscodeSettings []byte) string {
	if !vscodeUsesKayaLauncher(vscodeSettings) {
		return ""
	}
	return fmt.Sprintf("point %q in %s at %s first, then remove the launcher link %s",
		WrapperSetting, VSCodeSettingsPath(opts), LaunchName, link)
}

// vscodeUsesKayaLauncher says whether the VS Code settings content starts Claude Code through a
// launcher of the former name.
func vscodeUsesKayaLauncher(content []byte) bool {
	if content == nil {
		return false
	}
	settings, err := jsonedit.Parse(content)
	if err != nil {
		return strings.Contains(string(content), KayaLaunchName)
	}
	raw, ok := settings.Get(WrapperSetting)
	if !ok {
		return false
	}
	var wrapper string
	if json.Unmarshal(raw, &wrapper) != nil {
		return false
	}
	return filepath.Base(wrapper) == KayaLaunchName
}

// PreviewLeftovers is RemoveLeftovers for a dry run: it removes nothing and judges each leftover
// on the VS Code settings as plan would leave them, so that it names the same steps the real run
// would. It returns what the run would remove and, for the rest, what the user does by hand.
func PreviewLeftovers(opts Options, leftovers []Leftover, plan Plan) (removable, manual []string, err error) {
	settingsPath := VSCodeSettingsPath(opts)
	settings, err := readOptional(settingsPath)
	if err != nil {
		return nil, nil, err
	}
	for _, change := range plan.Changes {
		if change.Path == settingsPath && change.LinkTarget == "" {
			settings = change.After
		}
	}
	for _, leftover := range leftovers {
		if leftover.keptBy != nil {
			if step := leftover.keptBy(settings); step != "" {
				manual = append(manual, step)
				continue
			}
		}
		if leftover.remove == nil {
			manual = append(manual, "remove "+leftover.Description+" as root: "+leftover.rootStep)
			continue
		}
		removable = append(removable, leftover.Description)
	}
	return removable, manual, nil
}

// KayaShellBlocks names each shell rc file that still holds the claude() block of the former
// name. It writes nothing.
func KayaShellBlocks(opts Options) ([]string, error) {
	var paths []string
	for _, name := range []string{".bashrc", ".zshrc"} {
		path := filepath.Join(opts.Home, name)
		content, err := readOptional(path)
		if err != nil {
			return nil, err
		}
		if strings.Contains(string(content), kayaBlockStart) {
			paths = append(paths, path)
		}
	}
	return paths, nil
}

// RemoveLeftovers removes each leftover the user can remove and returns what it removed. For the
// others, and for one whose removal the system refused for lack of permission, it returns the
// sudo line that removes it; for one still in use, what the user does before removing it. Any
// other failure stops it.
func RemoveLeftovers(leftovers []Leftover) (removed, manual []string, err error) {
	for _, leftover := range leftovers {
		if leftover.remove != nil {
			err := leftover.remove()
			if err == nil {
				removed = append(removed, leftover.Description)
				continue
			}
			var kept keptLeftover
			if errors.As(err, &kept) {
				manual = append(manual, kept.step)
				continue
			}
			if !errors.Is(err, fs.ErrPermission) || leftover.rootStep == "" {
				return removed, manual, fmt.Errorf("remove %s: %w", leftover.Description, err)
			}
		}
		manual = append(manual, "remove "+leftover.Description+" as root: "+leftover.rootStep)
	}
	return removed, manual, nil
}
