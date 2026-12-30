// Package install builds oba kaya install, which sets a machine up to start Claude Code through
// Kaya's config delivery.
package install

import (
	"context"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"time"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/install"
)

// effectiveUID is the effective user id oba runs as.
var effectiveUID = os.Geteuid

// kayaEtcDir is the cloud marker folder of the former kaya name that install removes.
var kayaEtcDir = install.KayaEtcDir

// NewCmd builds the oba kaya install command.
func NewCmd() *cobra.Command {
	var installDryRun, installManaged, removeManaged, printServerManaged, printCloudPolicy bool
	var installCmd = &cobra.Command{
		Use:   "install",
		Short: "Start Claude Code through Kaya on this machine",
		Long: "Once per machine: sets the VS Code setting " + install.WrapperSetting + " to oba-skills-launch, defines " +
			"claude() { oba skills launch claude \"$@\"; } in ~/.bashrc and ~/.zshrc, and replaces the claude() block " +
			"of the former kaya CLI and the ConfigChange hook of an older version. Every file it changes is first " +
			"copied to <file>.oba-backup-<time>; a second run changes nothing.\n\n" +
			"It sets hook.skills-pre-commit and hook.skills-post-checkout in your global git config: git 2.54 or newer " +
			"runs them in every repository, beside the repository's own hooks, as the oba path found now with " +
			"skills git-hook <event>; they act only in a checkout Kaya delivers to. It also refreshes the cached " +
			"list of the organization's repositories with the machine token; a failure there is a warning.\n\n" +
			"Kaya's hooks, its session capture and its status line come from the managed settings drop-in " +
			install.DropInName + " of Claude Code, which no user or project setting can override. --managed renders " +
			"it into a new file in your temp folder and prints the one sudo line that installs it with /bin/mkdir and " +
			"/usr/bin/install; --remove-managed prints the sudo line that removes it. Kaya's hooks that an earlier " +
			"install registered in the Claude Code user settings stay there until oba kaya doctor --probe has proved " +
			"the drop-in in force; the next install then removes them.\n\n" +
			"For a Claude Code cloud environment, --print-cloud-policy prints the managed settings drop-in its setup " +
			"script installs: no bypass of permissions, deny rules, managed permission rules and hooks only, no " +
			"attribution, and Kaya's hooks. --print-managed prints the server-managed settings for the Claude Code " +
			"admin settings: merge, no attribution, and Kaya's hooks. Every hook there runs " + install.CloudObaPath +
			" only where the setup script wrote " + install.CloudMarkerPath + ", so on a laptop it does nothing. Both " +
			"print JSON only, write nothing, and run as root too.\n\n" +
			"What an install under the former kaya name left is removed after the new setup is in place: the " +
			"hook.kaya-* git hooks, the oba kaya shell block, the " + install.KayaLaunchName + " links and " +
			install.KayaEtcDir + "; for " + install.KayaDropInName + " and whatever else only root can remove, it " +
			"prints the sudo line.\n\n" +
			"Run it as your own user: every form that writes refuses to run as root, and oba never writes the managed " +
			"settings folder.",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if printServerManaged {
				return printSettings(cmd.OutOrStdout(), install.RenderServerManaged)
			}
			if printCloudPolicy {
				return printSettings(cmd.OutOrStdout(), install.RenderCloudPolicy)
			}
			if err := install.RefuseRoot(effectiveUID()); err != nil {
				return err
			}
			opts, err := installOptions()
			if err != nil {
				return err
			}
			w := cmd.OutOrStdout()
			if removeManaged {
				_, _ = fmt.Fprintln(w, "Remove the drop-in as root with this line, which runs only /bin/rm:")
				_, _ = fmt.Fprintln(w, install.RemoveManagedStep(opts.ManagedDir))
				_, _ = fmt.Fprintln(w, "Claude Code sessions started afterwards no longer get Kaya's hooks and status line from it.")
				return nil
			}
			if installManaged {
				return printManaged(w, opts, installDryRun)
			}
			plan, err := install.Build(opts)
			if err != nil {
				return err
			}
			gitPlan, err := install.BuildGitHooks(opts)
			if err != nil {
				return err
			}
			for _, item := range append(plan.Unchanged, gitPlan.Unchanged...) {
				_, _ = fmt.Fprintln(w, "Already set: "+item)
			}
			verb := "Changed"
			if installDryRun {
				verb = "Would change"
			}
			for _, change := range plan.Changes {
				_, _ = fmt.Fprintf(w, "%s %s: %s\n", verb, change.Path, change.Description)
			}
			for _, setting := range gitPlan.Settings {
				_, _ = fmt.Fprintf(w, "%s the global git config: set %s to %s\n", verb, setting.Key, setting.Value)
			}
			for _, item := range append(plan.Manual, gitPlan.Manual...) {
				_, _ = fmt.Fprintln(w, "By hand: "+item)
			}
			leftovers, err := install.FindLeftovers(opts)
			if err != nil {
				return err
			}
			if installDryRun {
				removable, manual, err := install.PreviewLeftovers(opts, leftovers, plan)
				if err != nil {
					return err
				}
				for _, item := range removable {
					_, _ = fmt.Fprintln(w, "Would remove "+item)
				}
				for _, item := range manual {
					_, _ = fmt.Fprintln(w, "By hand: "+item)
				}
				return nil
			}
			if len(plan.Changes) > 0 {
				backups, err := install.Apply(plan.Changes, time.Now())
				for _, backup := range backups {
					_, _ = fmt.Fprintln(w, "Backup: "+backup)
				}
				if err != nil {
					return err
				}
			}
			if err := install.ApplyGitHooks(opts, gitPlan.Settings); err != nil {
				return err
			}
			// The leftovers go only now, so that a failure above leaves the machine with the old
			// setup rather than with none.
			removed, manual, err := install.RemoveLeftovers(leftovers)
			for _, item := range removed {
				_, _ = fmt.Fprintln(w, "Removed "+item)
			}
			for _, item := range manual {
				_, _ = fmt.Fprintln(w, "By hand: "+item)
			}
			if err != nil {
				return err
			}
			refreshRepositoryList(cmd.Context(), w, cmd.ErrOrStderr())
			if len(plan.Changes) > 0 {
				_, _ = fmt.Fprintln(w, "Open a new terminal and restart VS Code to start Claude Code through Kaya.")
			}
			return nil
		},
	}

	installCmd.Flags().BoolVar(&installDryRun, "dry-run", false, "print the changes, or with --managed the drop-in, without writing anything")
	installCmd.Flags().BoolVar(&installManaged, "managed", false, "render the managed settings drop-in into a temp file and print the sudo line that installs it")
	installCmd.Flags().BoolVar(&removeManaged, "remove-managed", false, "print the sudo line that removes the managed settings drop-in")
	installCmd.Flags().BoolVar(&printServerManaged, "print-managed", false, "print the server-managed settings of a Claude Code cloud environment and write nothing")
	installCmd.Flags().BoolVar(&printCloudPolicy, "print-cloud-policy", false, "print the managed settings drop-in of a Claude Code cloud environment and write nothing")
	installCmd.MarkFlagsMutuallyExclusive("managed", "remove-managed", "print-managed", "print-cloud-policy")
	installCmd.MarkFlagsMutuallyExclusive("dry-run", "print-managed", "print-cloud-policy")
	return installCmd
}

// repositoryListTimeout bounds the refresh of the repository list, the machine token lookup
// included.
const repositoryListTimeout = 60 * time.Second

// refreshRepositoryList refreshes the cached list of the organization's repositories, by which
// the hooks recognise a checkout. A failure is a warning: the machine stays installed, and every
// sync refreshes the list again.
func refreshRepositoryList(ctx context.Context, w, stderr io.Writer) {
	list, err := delivery.RefreshRepositories(ctx, repositoryListTimeout)
	if err != nil {
		_, _ = fmt.Fprintln(stderr, "Warning: "+err.Error()+"; oba kaya sync in a checkout refreshes it again")
		return
	}
	_, _ = fmt.Fprintf(w, "Refreshed the repository list: %d repositories of the organization.\n", len(list.Remotes))
}

// printSettings prints the settings render renders and nothing else, so that the output can be
// redirected into a settings file. It writes no file, which is why it also runs as root: the setup
// script of a cloud environment runs as root and installs the cloud policy this way. A failed
// write fails the command, so that a setup script under set -e stops before it marks the
// environment as set up.
func printSettings(w io.Writer, render func() ([]byte, error)) error {
	content, err := render()
	if err != nil {
		return err
	}
	if _, err := w.Write(content); err != nil {
		return fmt.Errorf("print the settings: %w", err)
	}
	return nil
}

// printManaged renders the drop-in into a new file in the temp folder and prints the root step
// that installs it, or with dryRun prints the drop-in and writes nothing.
func printManaged(w io.Writer, opts install.Options, dryRun bool) error {
	plan, err := install.BuildManaged(opts)
	if err != nil {
		return err
	}
	if dryRun {
		_, _ = fmt.Fprintf(w, "Would install %s:\n", plan.Path)
		_, _ = w.Write(plan.Content)
		return nil
	}
	staged, err := plan.Stage(os.TempDir())
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(w, "Rendered %s into %s.\n", plan.Path, staged)
	_, _ = fmt.Fprintln(w, "Install it as root with this line, which runs only /bin/mkdir and /usr/bin/install:")
	_, _ = fmt.Fprintln(w, plan.InstallStep(staged))
	if _, err := os.Lstat(filepath.Join(opts.ManagedDir, install.KayaDropInName)); err == nil {
		_, _ = fmt.Fprintln(w, "Then remove the drop-in of the former kaya name, whose hooks would run beside it, with:")
		_, _ = fmt.Fprintln(w, install.RemoveKayaDropInStep(opts.ManagedDir))
	}
	_, _ = fmt.Fprintln(w, "Then run oba skills install, and oba skills doctor --probe in a connected checkout.")
	return nil
}

func installOptions() (install.Options, error) {
	home, err := os.UserHomeDir()
	if err != nil {
		return install.Options{}, fmt.Errorf("find the home directory: %w", err)
	}
	oba, err := obaPath()
	if err != nil {
		return install.Options{}, err
	}
	managedDir, err := install.ManagedDir(runtime.GOOS)
	if err != nil {
		return install.Options{}, err
	}
	inForce, err := install.DefaultInForcePath()
	if err != nil {
		return install.Options{}, err
	}
	opts := install.Options{
		Home: home, ConfigHome: os.Getenv("XDG_CONFIG_HOME"), ClaudeConfigDir: os.Getenv("CLAUDE_CONFIG_DIR"),
		GOOS: runtime.GOOS, Shell: os.Getenv("SHELL"), ObaPath: oba, ManagedDir: managedDir, InForcePath: inForce,
		KayaEtcDir: kayaEtcDir,
	}
	if launch, err := exec.LookPath(install.LaunchName); err == nil {
		if abs, err := filepath.Abs(launch); err == nil {
			opts.LaunchPath = abs
		}
	}
	return opts, nil
}

// obaPath is the path the hooks and the shell function run: oba as found on PATH, which
// survives an upgrade by Homebrew, else this binary.
func obaPath() (string, error) {
	if path, err := exec.LookPath("oba"); err == nil {
		if abs, err := filepath.Abs(path); err == nil {
			return abs, nil
		}
	}
	self, err := os.Executable()
	if err != nil {
		return "", fmt.Errorf("find the oba binary: %w", err)
	}
	return self, nil
}
