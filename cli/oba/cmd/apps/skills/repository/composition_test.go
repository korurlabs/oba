package repository

import (
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"reflect"
	"strings"
	"sync"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	dojoclient "github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// compositionFake holds the repositories and packs of one organization and answers the pack list
// of a repository; it records every call and the body of every replace.
type compositionFake struct {
	mu           sync.Mutex
	repositories []map[string]any
	calls        []string
	replaced     []map[string]any
	// replaceAnswer is the status and body of PUT /skills/repositories/{id}/packs.
	replaceAnswer func() (int, map[string]any)
}

func (f *compositionFake) recorded() ([]string, []map[string]any) {
	f.mu.Lock()
	defer f.mu.Unlock()
	return append([]string(nil), f.calls...), append([]map[string]any(nil), f.replaced...)
}

func (f *compositionFake) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.calls = append(f.calls, r.Method+" "+r.URL.Path)
	reply := func(status int, payload map[string]any) {
		w.WriteHeader(status)
		_ = json.NewEncoder(w).Encode(payload)
	}
	packList := map[string]any{"success": true, "data": map[string]any{"repositoryId": "r-api",
		"release": map[string]any{"number": 3}, "packs": []any{
			map[string]any{"id": "p-base", "name": "base", "required": true, "rootPath": nil},
			map[string]any{"id": idWeb, "name": "Web", "required": false, "rootPath": "apps/web"},
		}}}
	switch r.Method + " " + r.URL.Path {
	case "GET /skills/repositories":
		reply(http.StatusOK, map[string]any{"success": true, "data": f.repositories})
	case "GET /skills/packs":
		reply(http.StatusOK, map[string]any{"success": true, "data": orgPacks()})
	case "GET /skills/repositories/r-api/packs":
		reply(http.StatusOK, packList)
	case "PUT /skills/repositories/r-api/packs":
		var body map[string]any
		_ = json.NewDecoder(r.Body).Decode(&body)
		f.replaced = append(f.replaced, body)
		if f.replaceAnswer != nil {
			reply(f.replaceAnswer())
			return
		}
		reply(http.StatusOK, packList)
	default:
		w.WriteHeader(http.StatusNotFound)
	}
}

// setupComposition signs in to a compositionFake whose organization has the repositories api and
// apiary.
func setupComposition(t *testing.T) *compositionFake {
	t.Helper()
	clitest.SetupHome(t)
	fake := &compositionFake{repositories: []map[string]any{
		{"id": "r-apiary", "name": "apiary", "remoteUrl": "github.com/o/apiary", "status": "ACTIVE"},
		{"id": "r-api", "name": "api", "remoteUrl": "github.com/o/api", "status": "ACTIVE"},
	}}
	server := httptest.NewServer(fake)
	t.Cleanup(server.Close)
	clitest.LoginTo(t, server.URL, clitest.OrgIDAcme)
	return fake
}

func TestPacks_listsThePacksOfTheRepositoryOfAnyFormOfItsRemote(t *testing.T) {
	for _, remote := range []string{"github.com/o/api", "git@github.com:o/api.git", "https://user:secret@GitHub.com/O/api"} {
		fake := setupComposition(t)

		out, err := run(t, "repository", "packs", remote)

		want := "Packs of api (github.com/o/api), release 3:\n  base  (root)  required\n  Web  apps/web\n"
		if err != nil || out != want {
			t.Fatalf("%s: out = %q, err = %v", remote, out, err)
		}
		calls, replaced := fake.recorded()
		if !reflect.DeepEqual(calls, []string{"GET /skills/repositories", "GET /skills/repositories/r-api/packs"}) || replaced != nil {
			t.Fatalf("%s: calls = %v, replaced = %v", remote, calls, replaced)
		}
	}
}

func TestPacks_jsonIsOnlySkillsAnswer(t *testing.T) {
	setupComposition(t)

	out, err := run(t, "repository", "packs", "github.com/o/api", "--json")

	var answer map[string]any
	if err != nil || json.Unmarshal([]byte(out), &answer) != nil || answer["repositoryId"] != "r-api" || len(answer) != 3 {
		t.Fatalf("out = %q, err = %v", out, err)
	}
}

func TestPacks_aPartOfARemoteFindsNoRepositoryAndExitsTwo(t *testing.T) {
	fake := setupComposition(t)

	_, err := run(t, "repository", "packs", "github.com/o/ap", "--pack", "korur")

	if dojoclient.ExitCode(err) != 2 || err.Error() != "repository github.com/o/ap not found in this organization" {
		t.Fatalf("err = %v, exit %d", err, dojoclient.ExitCode(err))
	}
	if calls, _ := fake.recorded(); !reflect.DeepEqual(calls, []string{"GET /skills/repositories"}) {
		t.Fatalf("calls = %v", calls)
	}
}

func TestPacks_twoRepositoriesWithTheRemoteAreRefusedWithTheirIds(t *testing.T) {
	fake := setupComposition(t)
	fake.mu.Lock()
	fake.repositories = append(fake.repositories, map[string]any{"id": "r-api-2", "name": "api2", "remoteUrl": "github.com/o/api"})
	fake.mu.Unlock()

	_, err := run(t, "repository", "packs", "github.com/o/api", "--pack", "korur")

	if err == nil || !strings.Contains(err.Error(), "2 repositories have the remote github.com/o/api") ||
		!strings.Contains(err.Error(), "r-api-2") {
		t.Fatalf("err = %v", err)
	}
	if _, replaced := fake.recorded(); replaced != nil {
		t.Fatalf("replaced = %v", replaced)
	}
}

func TestPacks_aBlankOrUnacceptedRemoteIsRefusedBeforeAnyCall(t *testing.T) {
	fake := setupComposition(t)

	_, blank := run(t, "repository", "packs", " ")
	_, odd := run(t, "repository", "packs", "api")

	if blank == nil || !strings.HasPrefix(blank.Error(), "the remote is empty") {
		t.Fatalf("blank: err = %v", blank)
	}
	if odd == nil || odd.Error() != `"api" is not a git remote Skills accepts` {
		t.Fatalf("odd: err = %v", odd)
	}
	if calls, _ := fake.recorded(); calls != nil {
		t.Fatalf("calls = %v", calls)
	}
}

func TestPacks_packFlagsReplaceTheListAtTheRootInFlagOrder(t *testing.T) {
	fake := setupComposition(t)

	out, err := run(t, "repository", "packs", "github.com/o/api", "--pack", "web", "--pack", idKorur)

	if err != nil || !strings.HasPrefix(out, "Packs of api (github.com/o/api), release 3:\n") {
		t.Fatalf("out = %q, err = %v", out, err)
	}
	calls, replaced := fake.recorded()
	wantCalls := []string{"GET /skills/repositories", "GET /skills/packs", "PUT /skills/repositories/r-api/packs"}
	wantBody := []map[string]any{{"packs": []any{
		map[string]any{"packId": idWeb, "rootPath": nil}, map[string]any{"packId": idKorur, "rootPath": nil}}}}
	if !reflect.DeepEqual(calls, wantCalls) || !reflect.DeepEqual(replaced, wantBody) {
		t.Fatalf("calls = %v, replaced = %v", calls, replaced)
	}
}

func TestPacks_anUnknownPackReplacesNothing(t *testing.T) {
	fake := setupComposition(t)

	_, err := run(t, "repository", "packs", "github.com/o/api", "--pack", "korur", "--pack", "mobile")

	if dojoclient.ExitCode(err) != 2 || !strings.HasPrefix(err.Error(), `pack "mobile" not found in this organization`) {
		t.Fatalf("err = %v, exit %d", err, dojoclient.ExitCode(err))
	}
	if _, replaced := fake.recorded(); replaced != nil {
		t.Fatalf("replaced = %v", replaced)
	}
}

func TestPacks_replaceRefusalsSayWhatWentWrong(t *testing.T) {
	cases := []struct {
		status int
		code   string
		values map[string]any
		want   string
	}{
		{http.StatusForbidden, "GEN_SEC_002", nil,
			"only an OWNER of the organization may replace the packs of a repository: Skills API answered 403 GEN_SEC_002: refused"},
		{http.StatusNotFound, "KAY_NF_001", nil,
			"packs not replaced: the repository or a pack no longer exists in this organization: Skills API answered 404 KAY_NF_001: refused"},
		{http.StatusConflict, "KAY_CFG_003", map[string]any{"violations": []any{
			map[string]any{"path": ".agents/rules/a.md", "rule": "PATH_CONFLICT", "message": "two owners"}}},
			"packs not replaced: the pack list breaks a rule of the composition: Skills API answered 409 KAY_CFG_003: refused\n" +
				"  .agents/rules/a.md: PATH_CONFLICT: two owners"},
		{http.StatusUnprocessableEntity, "KAY_CFG_001", nil,
			"packs not replaced: the pack list breaks a rule of the composition: Skills API answered 422 KAY_CFG_001: refused"},
		{http.StatusBadRequest, "GEN_API_001", nil, "Skills API answered 400 GEN_API_001: refused"},
	}
	for _, tc := range cases {
		fake := setupComposition(t)
		fake.mu.Lock()
		fake.replaceAnswer = func() (int, map[string]any) { return refused(tc.status, tc.code, "refused", tc.values) }
		fake.mu.Unlock()

		out, err := run(t, "repository", "packs", "github.com/o/api", "--pack", "korur", "--json")

		if err == nil || err.Error() != tc.want || out != "" {
			t.Fatalf("%s: out = %q, err = %q", tc.code, out, err)
		}
		var apiErr *client.APIError
		if !errors.As(err, &apiErr) || apiErr.Code != tc.code {
			t.Fatalf("%s: the refusal is not kept: %v", tc.code, err)
		}
	}
}
