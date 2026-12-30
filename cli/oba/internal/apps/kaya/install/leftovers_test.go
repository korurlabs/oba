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
