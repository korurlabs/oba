package propose

import (
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

const (
	korurPackID = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
	obaPackID   = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
)

// setupChildPack is a delivered checkout on release 1 with AGENTS.md edited, signed in to an
// organization with the packs korur and its child oba, and a Kaya that accepts every proposal.
func setupChildPack(t *testing.T) *skillstest.FakeKaya {
	t.Helper()
	kaya, root := skillstest.SetupDelivery(t)
	kaya.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", ".agents/skills/demo/SKILL.md": "skill v1\n"}, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil {
		t.Fatalf("sync: %s, %v", out, err)
	}
	clitest.LoginTo(t, os.Getenv(config.EnvAPIURL), clitest.OrgIDAcme)
	kaya.Packs = []map[string]any{
		{"id": korurPackID, "name": "korur"},
		{"id": obaPackID, "name": "oba", "parentPackId": korurPackID},
	}
	kaya.Propose = func(map[string]any) (int, map[string]any) {
		return http.StatusCreated, map[string]any{"success": true, "data": map[string]any{
			"proposalId": "p-1", "number": 2, "status": "IN_REVIEW", "packId": obaPackID, "name": "oba",
			"releaseNumber": 1, "executableChange": false, "reviewUrl": "https://kaya.korur.com/changes/p-1",
		}}
	}
	if err := os.Remove(filepath.Join(root, "AGENTS.md")); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(root, "AGENTS.md"), []byte("rules for oba\n"), 0o644); err != nil {
		t.Fatal(err)
	}
	return kaya
}

func TestPropose_packNamedByName_sendsItsIDAsTheTarget(t *testing.T) {
	kaya := setupChildPack(t)

	out, err := run(t, "", "propose", "--reason", "Override the core rules for oba", "--pack", "OBA", "AGENTS.md")

	if err != nil || !strings.Contains(out, "Proposal 2 of oba is in review") {
		t.Fatalf("propose: %s, %v", out, err)
	}
	if len(kaya.Proposals) != 1 || kaya.Proposals[0]["targetPackId"] != obaPackID {
		t.Fatalf("proposals = %v", kaya.Proposals)
	}
}

func TestPropose_withoutPack_sendsNoTarget(t *testing.T) {
	kaya := setupChildPack(t)

	if out, err := run(t, "", "propose", "--reason", "Tighten the core rules", "AGENTS.md"); err != nil {
		t.Fatalf("propose: %s, %v", out, err)
	}
	if _, sent := kaya.Proposals[0]["targetPackId"]; sent {
		t.Fatalf("body = %v", kaya.Proposals[0])
	}
}

func TestPropose_unknownPack_stopsBeforeSendingAndListsThePacks(t *testing.T) {
	kaya := setupChildPack(t)

	out, err := run(t, "", "propose", "--reason", "Override the core rules", "--pack", "frontend", "AGENTS.md")

	if err == nil || !strings.Contains(err.Error(), `pack "frontend" not found in this organization; its packs are: korur, oba`) {
		t.Fatalf("unknown pack: %s, %v", out, err)
	}
	if len(kaya.Proposals) != 0 {
		t.Fatalf("proposals sent = %d", len(kaya.Proposals))
	}
}

func TestPropose_packThatCannotTakeThePaths_explainsTheRefusal(t *testing.T) {
	kaya := setupChildPack(t)
	kaya.Propose = func(map[string]any) (int, map[string]any) {
		return http.StatusUnprocessableEntity, map[string]any{"success": false, "error": map[string]any{
			"code": "KAY_CFG_040", "message": "The chosen pack cannot hold these paths",
			"errorValues": map[string]any{"targetPackId": korurPackID, "owners": map[string]any{obaPackID: []any{"AGENTS.md"}}},
		}}
	}

	out, err := run(t, "", "propose", "--reason", "Move the oba rules up", "--pack", "korur", "AGENTS.md")

	if err == nil || !strings.Contains(err.Error(), "The pack named with --pack ("+korurPackID+") cannot take these paths") ||
		!strings.Contains(err.Error(), "pack "+obaPackID+": AGENTS.md") {
		t.Fatalf("refusal: %s, %v", out, err)
	}
}
