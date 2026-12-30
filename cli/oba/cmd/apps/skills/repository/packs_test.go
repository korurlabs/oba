package repository

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"reflect"
	"strings"
	"sync"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	idKorur = "11111111-1111-4111-8111-111111111111"
	idWeb   = "22222222-2222-4222-8222-222222222222"
	idWebA  = "33333333-3333-4333-8333-333333333333"
	idWebB  = "44444444-4444-4444-8444-444444444444"
)

// packsFake answers GET /skills/packs with a fixed list, counts the reads, and hands every other
// request to the connect fake.
type packsFake struct {
	*fakeRepositories
	mu    sync.Mutex
	reads int
}

func (p *packsFake) readCount() int {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.reads
}

// setupWithPacks signs in to a server whose pack list is the one given.
func setupWithPacks(t *testing.T, packs []map[string]any) *packsFake {
	t.Helper()
	clitest.SetupHome(t)
	fake := &packsFake{fakeRepositories: &fakeRepositories{answer: created}}
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method == http.MethodGet && r.URL.Path == "/skills/packs" {
			fake.mu.Lock()
			fake.reads++
			fake.mu.Unlock()
			_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": packs})
			return
		}
		fake.ServeHTTP(w, r)
	}))
	t.Cleanup(server.Close)
	clitest.LoginTo(t, server.URL, clitest.OrgIDAcme)
	return fake
}

func orgPacks() []map[string]any {
	return []map[string]any{
		{"id": idKorur, "name": "korur"},
		{"id": idWeb, "name": "Web"},
	}
}

const remote = "https://github.com/korurlabs/kara.git"

func sentPacks(t *testing.T, fake *packsFake) []any {
	t.Helper()
	sent := fake.sent()
	if len(sent) != 1 {
		t.Fatalf("sent = %+v, want one connect", sent)
	}
	packs, _ := sent[0]["packs"].([]any)
	return packs
}

func TestAddPack_bodyCarriesThePacksInFlagOrder(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	_, err := run(t, "repository", "add", remote, "--pack", "Web", "--pack", "korur")

	if err != nil {
		t.Fatal(err)
	}
	want := []any{map[string]any{"packId": idWeb}, map[string]any{"packId": idKorur}}
	if got := sentPacks(t, fake); !reflect.DeepEqual(got, want) {
		t.Fatalf("packs = %+v, want %+v", got, want)
	}
	if fake.readCount() != 1 {
		t.Fatalf("pack list read %d times, want 1", fake.readCount())
	}
}

func TestAddPack_matchesByIdExactNameAndCaseIgnoredName(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	_, err := run(t, "repository", "add", remote, "--pack", strings.ToUpper(idKorur), "--pack", "Web")
	if err != nil {
		t.Fatal(err)
	}
	want := []any{map[string]any{"packId": idKorur}, map[string]any{"packId": idWeb}}
	if got := sentPacks(t, fake); !reflect.DeepEqual(got, want) {
		t.Fatalf("by id and exact name: packs = %+v, want %+v", got, want)
	}

	fake2 := setupWithPacks(t, orgPacks())
	_, err = run(t, "repository", "add", remote, "--pack", "  KORUR ")
	if err != nil {
		t.Fatal(err)
	}
	want = []any{map[string]any{"packId": idKorur}}
	if got := sentPacks(t, fake2); !reflect.DeepEqual(got, want) {
		t.Fatalf("case ignored: packs = %+v, want %+v", got, want)
	}
}

func TestAddPack_anExactNameWinsOverACaseIgnoredOne(t *testing.T) {
	fake := setupWithPacks(t, []map[string]any{
		{"id": idWebA, "name": "web"},
		{"id": idWebB, "name": "Web"},
	})

	_, err := run(t, "repository", "add", remote, "--pack", "Web")

	if err != nil {
		t.Fatal(err)
	}
	want := []any{map[string]any{"packId": idWebB}}
	if got := sentPacks(t, fake); !reflect.DeepEqual(got, want) {
		t.Fatalf("packs = %+v, want %+v", got, want)
	}
}

func TestAddPack_anUnknownNameExitsTwoAndSendsNoConnect(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	out, err := run(t, "repository", "add", remote, "--pack", "korur", "--pack", "nope")

	if err == nil || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	want := `pack "nope" not found in this organization; its packs are: Web, korur`
	if !strings.Contains(err.Error(), want) {
		t.Fatalf("err = %q, want it to contain %q", err, want)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a connect was sent: %+v", got)
	}
	if out != "" {
		t.Fatalf("out = %q", out)
	}
}

func TestAddPack_anUnknownIdExitsTwoAndSendsNoConnect(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	_, err := run(t, "repository", "add", remote, "--pack", "99999999-9999-4999-8999-999999999999")

	if err == nil || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a connect was sent: %+v", got)
	}
}

func TestAddPack_anOrganizationWithoutPacksSaysSo(t *testing.T) {
	fake := setupWithPacks(t, nil)

	_, err := run(t, "repository", "add", remote, "--pack", "korur")

	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "it has no packs yet") {
		t.Fatalf("err = %v", err)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a connect was sent: %+v", got)
	}
}

func TestAddPack_anAmbiguousNameListsTheIdsAndSendsNoConnect(t *testing.T) {
	fake := setupWithPacks(t, []map[string]any{
		{"id": idWebA, "name": "WEB"},
		{"id": idWebB, "name": "web"},
	})

	_, err := run(t, "repository", "add", remote, "--pack", "Web")

	if err == nil || client.ExitCode(err) == 2 {
		t.Fatalf("err = %v", err)
	}
	for _, want := range []string{"2 packs are named", "  " + idWebA + "  WEB", "  " + idWebB + "  web"} {
		if !strings.Contains(err.Error(), want) {
			t.Fatalf("err = %q, want it to contain %q", err, want)
		}
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a connect was sent: %+v", got)
	}
}

func TestAddPack_aPackGivenTwiceIsRefused(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	_, err := run(t, "repository", "add", remote, "--pack", "Web", "--pack", idWeb)

	if err == nil || !strings.Contains(err.Error(), "name the same pack Web ("+idWeb+"); give each pack once") {
		t.Fatalf("err = %v", err)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a connect was sent: %+v", got)
	}
}

func TestAddPack_anEmptyValueIsRefusedBeforeAnyCall(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	_, err := run(t, "repository", "add", remote, "--pack", "  ")

	if err == nil || !strings.Contains(err.Error(), "a --pack value is empty") {
		t.Fatalf("err = %v", err)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a connect was sent: %+v", got)
	}
}

func TestAddPack_withoutTheFlagNoPackListIsReadAndNoPacksAreSent(t *testing.T) {
	fake := setupWithPacks(t, orgPacks())

	_, err := run(t, "repository", "add", remote)

	if err != nil {
		t.Fatal(err)
	}
	if fake.readCount() != 0 {
		t.Fatalf("GET /skills/packs was called %d times", fake.readCount())
	}
	want := []map[string]any{{"remoteUrl": remote}}
	if got := fake.sent(); !reflect.DeepEqual(got, want) {
		t.Fatalf("sent = %+v, want %+v", got, want)
	}
}
