package install

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonedit"
)

func TestFindLeftovers_namesTheKayaDropInAndLeavesItsRemovalToRoot(t *testing.T) {
	home, managed := t.TempDir(), t.TempDir()
	t.Setenv("PATH", t.TempDir())
	write(t, filepath.Join(managed, KayaDropInName), "{}")
	write(t, filepath.Join(managed, DropInName), "{}")

	leftovers, err := FindLeftovers(Options{Home: home, ManagedDir: managed})
	if err != nil {
		t.Fatal(err)
	}
	if len(leftovers) != 1 || !strings.Contains(leftovers[0].Description, filepath.Join(managed, KayaDropInName)) {
		t.Fatalf("leftovers = %+v", leftovers)
	}
	removed, manual, err := RemoveLeftovers(leftovers)
	if err != nil || len(removed) != 0 || len(manual) != 1 ||
		!strings.HasSuffix(manual[0], "as root: sudo /bin/rm -f "+filepath.Join(managed, KayaDropInName)) {
		t.Fatalf("removed %q, manual %q, err %v", removed, manual, err)
	}
	if _, err := os.Stat(filepath.Join(managed, KayaDropInName)); err != nil {
		t.Fatalf("the drop-in only root may remove was touched: %v", err)
	}
}

func TestRemoveLeftovers_printsTheSudoLineForALinkTheUserCannotRemove(t *testing.T) {
	if os.Geteuid() == 0 {
		t.Skip("root removes the link from a read-only folder")
	}
	home, bin := t.TempDir(), t.TempDir()
	t.Setenv("PATH", bin)
	oba := filepath.Join(t.TempDir(), "oba")
	if err := os.WriteFile(oba, []byte("#!/bin/sh\n"), 0o700); err != nil { // #nosec G306 -- LookPath takes only an executable
		t.Fatal(err)
	}
	link := filepath.Join(bin, KayaLaunchName)
	if err := os.Symlink(oba, link); err != nil {
		t.Fatal(err)
	}
	if err := os.Chmod(bin, 0o500); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = os.Chmod(bin, 0o700) }) // #nosec G302 -- lets the test clean its temp folder

	leftovers, err := FindLeftovers(Options{Home: home})
	if err != nil {
		t.Fatal(err)
	}
	removed, manual, err := RemoveLeftovers(leftovers)
	if err != nil || len(removed) != 0 || len(manual) != 1 || !strings.HasSuffix(manual[0], "as root: sudo /bin/rm -f "+link) {
		t.Fatalf("removed %q, manual %q, err %v", removed, manual, err)
	}
}

func TestFindLeftovers_leavesAFileOfTheUsersOwnUnderTheLauncherName(t *testing.T) {
	home := t.TempDir()
	t.Setenv("PATH", t.TempDir())
	write(t, filepath.Join(home, ".local", "share", "oba", "bin", KayaLaunchName), "#!/bin/sh\n")

	leftovers, err := FindLeftovers(Options{Home: home})
	if err != nil || len(leftovers) != 0 {
		t.Fatalf("leftovers = %+v, %v", leftovers, err)
	}
}

func TestKayaShellBlocks_namesTheRcFilesThatStillHoldTheKayaBlock(t *testing.T) {
	home := t.TempDir()
	write(t, filepath.Join(home, ".bashrc"), "# >>> oba kaya >>>\nclaude() { oba kaya launch claude \"$@\"; }\n# <<< oba kaya <<<\n")
	write(t, filepath.Join(home, ".zshrc"), "# >>> oba skills >>>\nclaude() { oba skills launch claude \"$@\"; }\n# <<< oba skills <<<\n")

	paths, err := KayaShellBlocks(Options{Home: home})
	if err != nil || len(paths) != 1 || paths[0] != filepath.Join(home, ".bashrc") {
		t.Fatalf("paths = %q, %v", paths, err)
	}
}

func TestKayaGroups_takeTheSkillsHooksForKayasOwnAsWellAsTheKayaOnes(t *testing.T) {
	if !RegistersRecordHook([]byte(`{"hooks":{"Stop":[{"hooks":[{"type":"command","command":"/usr/local/bin/oba skills hook record"}]}]}}`)) {
		t.Fatal("the record hook under the skills name was not found")
	}
	hooks, err := jsonedit.Parse([]byte(`{"SessionStart":[` +
		`{"hooks":[{"type":"command","command":"/usr/local/bin/oba skills hook session-start"}]},` +
		`{"hooks":[{"type":"command","command":"/usr/local/bin/oba kaya hook session-start"}]},` +
		`{"hooks":[{"type":"command","command":"my-guard.sh"}]}]}`))
	if err != nil {
		t.Fatal(err)
	}
	kept, err := withoutKayaGroup(hooks, "SessionStart", "session-start")
	if err != nil || len(kept) != 1 || !strings.Contains(string(kept[0]), "my-guard.sh") {
		t.Fatalf("kept = %s, %v", kept, err)
	}
}

// kayaLaunchLinkIn creates the launcher link of the former name that an earlier install made in
// home and returns its path.
func kayaLaunchLinkIn(t *testing.T, home string) string {
	t.Helper()
	link := filepath.Join(home, ".local", "share", "oba", "bin", KayaLaunchName)
	if err := os.MkdirAll(filepath.Dir(link), 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.Symlink(filepath.Join(home, "oba"), link); err != nil {
		t.Fatal(err)
	}
	return link
}

func TestRemoveLeftovers_keepsTheKayaLauncherWhileACommentedVSCodeSettingStillNamesIt(t *testing.T) {
	home := t.TempDir()
	t.Setenv("PATH", t.TempDir())
	link := kayaLaunchLinkIn(t, home)
	opts := Options{Home: home, GOOS: "linux"}
	settings := VSCodeSettingsPath(opts)
	write(t, settings, "{\n  // Claude Code through Kaya\n  \""+WrapperSetting+"\": \""+link+"\",\n}\n")

	leftovers, err := FindLeftovers(opts)
	if err != nil || len(leftovers) != 1 {
		t.Fatalf("leftovers = %+v, %v", leftovers, err)
	}
	removed, manual, err := RemoveLeftovers(leftovers)
	if err != nil || len(removed) != 0 || len(manual) != 1 ||
		!strings.Contains(manual[0], "at "+LaunchName+" first") || !strings.Contains(manual[0], settings) ||
		!strings.HasSuffix(manual[0], "remove the launcher link "+link) {
		t.Fatalf("removed %q, manual %q, err %v", removed, manual, err)
	}
	if _, err := os.Lstat(link); err != nil {
		t.Fatalf("the launcher VS Code still starts Claude Code through was removed: %v", err)
	}
}

func TestRemoveLeftovers_removesTheKayaLauncherOnceVSCodeNamesTheNewOne(t *testing.T) {
	home := t.TempDir()
	t.Setenv("PATH", t.TempDir())
	link := kayaLaunchLinkIn(t, home)
	opts := Options{Home: home, GOOS: "linux"}
	write(t, VSCodeSettingsPath(opts), `{"`+WrapperSetting+`":"`+filepath.Join(filepath.Dir(link), LaunchName)+`"}`)

	leftovers, err := FindLeftovers(opts)
	if err != nil {
		t.Fatal(err)
	}
	removed, manual, err := RemoveLeftovers(leftovers)
	if err != nil || len(removed) != 1 || len(manual) != 0 {
		t.Fatalf("removed %q, manual %q, err %v", removed, manual, err)
	}
	if _, err := os.Lstat(link); !os.IsNotExist(err) {
		t.Fatalf("the launcher link of the former name is still there: %v", err)
	}
}

func TestPreviewLeftovers_keepsTheKayaLauncherWhileACommentedVSCodeSettingStillNamesIt(t *testing.T) {
	home := t.TempDir()
	t.Setenv("PATH", t.TempDir())
	link := kayaLaunchLinkIn(t, home)
	opts := Options{Home: home, GOOS: "linux"}
	settings := VSCodeSettingsPath(opts)
	write(t, settings, "{\n  // Claude Code through Kaya\n  \""+WrapperSetting+"\": \""+link+"\",\n}\n")

	leftovers, err := FindLeftovers(opts)
	if err != nil || len(leftovers) != 1 {
		t.Fatalf("leftovers = %+v, %v", leftovers, err)
	}
	removable, manual, err := PreviewLeftovers(opts, leftovers, Plan{})
	if err != nil || len(removable) != 0 || len(manual) != 1 ||
		!strings.HasSuffix(manual[0], "remove the launcher link "+link) {
		t.Fatalf("removable %q, manual %q, err %v", removable, manual, err)
	}
	if _, err := os.Lstat(link); err != nil {
		t.Fatalf("a dry run removed the launcher link: %v", err)
	}
}

func TestPreviewLeftovers_removesTheKayaLauncherWhenThePlanPointsVSCodeAtTheNewOne(t *testing.T) {
	home := t.TempDir()
	t.Setenv("PATH", t.TempDir())
	link := kayaLaunchLinkIn(t, home)
	opts := Options{Home: home, GOOS: "linux"}
	settings := VSCodeSettingsPath(opts)
	write(t, settings, `{"`+WrapperSetting+`":"`+link+`"}`)
	plan := Plan{Changes: []Change{{
		Path:  settings,
		After: []byte(`{"` + WrapperSetting + `":"` + filepath.Join(filepath.Dir(link), LaunchName) + `"}`),
	}}}

	leftovers, err := FindLeftovers(opts)
	if err != nil {
		t.Fatal(err)
	}
	removable, manual, err := PreviewLeftovers(opts, leftovers, plan)
	if err != nil || len(removable) != 1 || removable[0] != "the launcher link "+link || len(manual) != 0 {
		t.Fatalf("removable %q, manual %q, err %v", removable, manual, err)
	}
}
