package pack

import (
	"encoding/json"
	"errors"
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	dojoclient "github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestPackCreate_aRootPackSendsNulls(t *testing.T) {
	fake := setup(t, 0)

	out, err := run(t, "pack", "create", "web")

	if err != nil || out != "Created pack web (p-new).\n" {
		t.Fatalf("out = %q, err = %v", out, err)
	}
	want := []map[string]any{{"name": "web", "description": nil, "parentPackId": nil}}
	if got := fake.posted(); !reflect.DeepEqual(got, want) {
		t.Fatalf("posts = %v, want %v", got, want)
	}
}

func TestPackCreate_parentByNameIgnoringCaseOrIdAndTheDescription(t *testing.T) {
	for _, parent := range []string{"BASE", "p-base"} {
		fake := setup(t, 0)
		fake.set(func(f *fakePacks) {
			f.packs = append(f.packs, map[string]any{"id": "22222222-2222-4222-8222-222222222222", "name": "mobile"})
			f.packs[1]["id"] = "11111111-1111-4111-8111-111111111111"
		})
		if parent == "p-base" {
			parent = "11111111-1111-4111-8111-111111111111"
		}

		out, err := run(t, "pack", "create", "web-java", "--parent", parent, "--description", " Java rules ")

		if err != nil || out != "Created pack web-java (p-new), a child of base.\n" {
			t.Fatalf("parent %s: out = %q, err = %v", parent, out, err)
		}
		want := []map[string]any{{"name": "web-java", "description": "Java rules", "parentPackId": "11111111-1111-4111-8111-111111111111"}}
		if got := fake.posted(); !reflect.DeepEqual(got, want) {
			t.Fatalf("posts = %v, want %v", got, want)
		}
	}
}

func TestPackCreate_jsonIsOnlySkillsAnswer(t *testing.T) {
	setup(t, 0)

	out, err := run(t, "pack", "create", "web-java", "--parent", "web", "--json")

	var answer map[string]any
	if err != nil || json.Unmarshal([]byte(out), &answer) != nil {
		t.Fatalf("out = %q, err = %v", out, err)
	}
	want := map[string]any{"id": "p-new", "name": "web-java", "description": nil, "parentPackId": "p-web"}
	if !reflect.DeepEqual(answer, want) {
		t.Fatalf("answer = %v, want %v", answer, want)
	}
}

func TestPackCreate_anUnknownOrEmptyParentCreatesNothing(t *testing.T) {
	fake := setup(t, 0)

	_, unknown := run(t, "pack", "create", "web-java", "--parent", "mobile")
	_, empty := run(t, "pack", "create", "web-java", "--parent", " ")

	if dojoclient.ExitCode(unknown) != 2 || unknown.Error() != `pack "mobile" not found in this organization; its packs are: base, web` {
		t.Fatalf("unknown: err = %v, exit %d", unknown, dojoclient.ExitCode(unknown))
	}
	if empty == nil || !strings.HasPrefix(empty.Error(), "--parent is empty") {
		t.Fatalf("empty: err = %v", empty)
	}
	if posts := fake.posted(); len(posts) != 0 {
		t.Fatalf("posts = %v", posts)
	}
}

func TestPackCreate_refusalsSayWhatWentWrong(t *testing.T) {
	cases := []struct {
		status    int
		code      string
		wantStart string
	}{
		{http.StatusForbidden, "GEN_SEC_002", "only an OWNER of the organization may create a pack: "},
		{http.StatusConflict, "KAY_CFG_008", `not created: the organization already has a pack named "web": `},
		{http.StatusNotFound, "KAY_NF_001", "not created: the parent pack no longer exists in this organization: "},
		{http.StatusUnprocessableEntity, "GEN_VAL_001", "Skills API answered 422 GEN_VAL_001: "},
	}
	for _, tc := range cases {
		fake := setup(t, 0)
		fake.set(func(f *fakePacks) {
			f.createAnswer = func(map[string]any) (int, map[string]any) {
				return tc.status, map[string]any{"success": false, "error": map[string]any{"code": tc.code, "message": "refused"}}
			}
		})

		out, err := run(t, "pack", "create", "web", "--parent", "base")

		if err == nil || !strings.HasPrefix(err.Error(), tc.wantStart) || out != "" {
			t.Fatalf("%s: out = %q, err = %v", tc.code, out, err)
		}
		var apiErr *client.APIError
		if !errors.As(err, &apiErr) || apiErr.Code != tc.code {
			t.Fatalf("%s: the refusal is not kept: %v", tc.code, err)
		}
	}
}
