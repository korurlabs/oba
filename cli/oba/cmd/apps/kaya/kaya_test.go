package kaya

import (
	"bytes"
	"strings"
	"testing"

	"github.com/spf13/cobra"
)

// runGroup runs the group under a root as oba does and returns what it printed.
func runGroup(t *testing.T, args ...string) string {
	t.Helper()
	var out bytes.Buffer
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(NewCmd())
	root.SetOut(&out)
	root.SetErr(&out)
	root.SetArgs(args)
	if err := root.Execute(); err != nil {
		t.Fatalf("oba %s: %v\n%s", strings.Join(args, " "), err, out.String())
	}
	return out.String()
}

func TestNewCmd_runsEverySubcommandAlsoAsObaSkills(t *testing.T) {
	underSkills := runGroup(t, "skills", "install", "--print-managed")
	underKaya := runGroup(t, "kaya", "install", "--print-managed")

	if underSkills == "" || underSkills != underKaya {
		t.Fatalf("oba skills install --print-managed printed\n%s\nwhile oba kaya install --print-managed printed\n%s", underSkills, underKaya)
	}
	if !strings.Contains(underSkills, "/usr/local/bin/oba skills hook session-start") {
		t.Fatalf("the hooks do not call oba skills:\n%s", underSkills)
	}
}
