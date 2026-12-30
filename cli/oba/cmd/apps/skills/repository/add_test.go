package repository

import (
	"encoding/json"
	"errors"
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

func TestAdd_postsTheRemoteGivenCleanedOfCredentials(t *testing.T) {
	fake := setup(t)

	out, err := run(t, "repository", "add", "https://user:s3cret@github.com/korurlabs/kara.git")

	if err != nil {
		t.Fatal(err)
	}
	want := "Connected kara (https://github.com/korurlabs/kara.git): release 1, 12 files.\n" +
		"Run oba skills sync in a checkout of it to deliver it.\n"
	if out != want {
		t.Fatalf("out = %q, want %q", out, want)
	}
	wantSent := []map[string]any{{"remoteUrl": "https://github.com/korurlabs/kara.git"}}
	if got := fake.sent(); !reflect.DeepEqual(got, wantSent) {
		t.Fatalf("sent = %+v, want %+v", got, wantSent)
	}
}

func TestAdd_nameFlagIsSentTrimmedAndTheAliasWorks(t *testing.T) {
	fake := setup(t)

	_, err := run(t, "repo", "add", "https://github.com/korurlabs/kara.git", "--name", "  Kara  ")

	if err != nil {
		t.Fatal(err)
	}
	want := []map[string]any{{"remoteUrl": "https://github.com/korurlabs/kara.git", "name": "Kara"}}
	if got := fake.sent(); !reflect.DeepEqual(got, want) {
		t.Fatalf("sent = %+v, want %+v", got, want)
	}
}

func TestAdd_oneFileIsSingular(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(body map[string]any) (int, map[string]any) {
			status, payload := created(body)
			payload["data"].(map[string]any)["release"].(map[string]any)["fileCount"] = 1
			return status, payload
		}
	})

	out, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git")

	if err != nil || !strings.Contains(out, "release 1, 1 file.\n") {
		t.Fatalf("out = %q, err = %v", out, err)
	}
}

func TestAdd_noArgumentReadsTheOriginOfTheCheckout(t *testing.T) {
	fake := setup(t)
	gitRepo(t, "https://token:x@github.com/korurlabs/kara.git")

	out, err := run(t, "repository", "add")

	if err != nil || !strings.HasPrefix(out, "Connected kara (https://github.com/korurlabs/kara.git): release 1") {
		t.Fatalf("out = %q, err = %v", out, err)
	}
	want := []map[string]any{{"remoteUrl": "https://github.com/korurlabs/kara.git"}}
	if got := fake.sent(); !reflect.DeepEqual(got, want) {
		t.Fatalf("sent = %+v, want %+v", got, want)
	}
}

func TestAdd_outsideACheckoutItFailsAndSendsNothing(t *testing.T) {
	fake := setup(t)
	plainDir(t)

	_, err := run(t, "repository", "add")

	if err == nil || err.Error() != "not in a git checkout; give the remote" {
		t.Fatalf("err = %v", err)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a request was sent: %+v", got)
	}
}

func TestAdd_aCheckoutWithoutOriginFailsAndSendsNothing(t *testing.T) {
	fake := setup(t)
	gitRepo(t, "")

	_, err := run(t, "repository", "add")

	if err == nil || !strings.Contains(err.Error(), "read the origin remote of") {
		t.Fatalf("err = %v", err)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a request was sent: %+v", got)
	}
}

func TestAdd_aBlankRemoteArgumentIsRefusedLocally(t *testing.T) {
	fake := setup(t)

	_, err := run(t, "repository", "add", "   ")

	if err == nil || !strings.HasPrefix(err.Error(), "the remote is empty") {
		t.Fatalf("err = %v", err)
	}
	if got := fake.sent(); len(got) != 0 {
		t.Fatalf("a request was sent: %+v", got)
	}
}

func TestAdd_moreThanOneArgumentIsRefused(t *testing.T) {
	setup(t)

	if _, err := run(t, "repository", "add", "a", "b"); err == nil {
		t.Fatal("two remotes were accepted")
	}
}

func TestAdd_jsonIsSkillsAnswerWithEveryField(t *testing.T) {
	setup(t)

	out, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git", "--json")

	var answer map[string]any
	if err != nil || json.Unmarshal([]byte(out), &answer) != nil {
		t.Fatalf("out = %q, err = %v", out, err)
	}
	release, _ := answer["release"].(map[string]any)
	repository, _ := answer["repository"].(map[string]any)
	if release["keyId"] != "k1" || release["number"] != float64(1) || repository["status"] != "ACTIVE" {
		t.Fatalf("answer = %v", answer)
	}
	if _, has := release["files"]; has {
		t.Fatalf("the answer was re-encoded: %v", release)
	}
}

func TestAdd_aNonOwnerIsToldOnlyAnOwnerMayConnect(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(map[string]any) (int, map[string]any) {
			return refused(http.StatusForbidden, "GEN_SEC_002", "Insufficient permissions", nil)
		}
	})

	out, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git")

	if err == nil || !strings.HasPrefix(err.Error(), "only an OWNER of the organization may connect a repository: ") {
		t.Fatalf("err = %v", err)
	}
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) || apiErr.Status != http.StatusForbidden {
		t.Fatalf("the refusal is not kept: %v", err)
	}
	if out != "" {
		t.Fatalf("a refused connect printed %q", out)
	}
}

func TestAdd_aDuplicateNamesTheExistingRepository(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(map[string]any) (int, map[string]any) {
			return refused(http.StatusConflict, "KAY_VAL_019", "Repository exists",
				map[string]any{"repositoryId": "r-9", "status": "ARCHIVED"})
		}
	})

	_, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git")

	want := "not connected: the organization already has this repository (id r-9, ARCHIVED): "
	if err == nil || !strings.HasPrefix(err.Error(), want) {
		t.Fatalf("err = %v, want prefix %q", err, want)
	}
	if !client.IsCode(err, client.CodeRepositoryExists) {
		t.Fatalf("the refusal is not kept: %v", err)
	}
}

func TestAdd_aDuplicateWithoutDetailsSaysUnknown(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(map[string]any) (int, map[string]any) {
			return refused(http.StatusConflict, "KAY_VAL_019", "Repository exists", map[string]any{"repositoryId": 5})
		}
	})

	_, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git")

	if err == nil || !strings.Contains(err.Error(), "(id unknown, unknown)") {
		t.Fatalf("err = %v", err)
	}
}

func TestAdd_noApprovedVersionSaysWhatToDoFirst(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(map[string]any) (int, map[string]any) {
			return refused(http.StatusConflict, "KAY_CFG_038", "Nothing approved", nil)
		}
	})

	out, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git")

	want := "not connected: no pack the repository would compose has an approved version, so it " +
		"would get no release; approve a version of a pack and pass it with --pack, or mark a pack required"
	if err == nil || err.Error() != want {
		t.Fatalf("err = %q, want %q", err, want)
	}
	if !client.IsCode(err, client.CodeNothingApproved) {
		t.Fatalf("the API error is not reachable: %v", err)
	}
	if out != "" {
		t.Fatalf("a refused connect printed %q", out)
	}
}

func TestAdd_aRefusalListsEveryViolation(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(map[string]any) (int, map[string]any) {
			return refused(http.StatusUnprocessableEntity, "KAY_CFG_001", "Composition breaks a rule",
				map[string]any{"violations": []any{
					map[string]any{"path": ".agents/rules/style.md", "rule": "LOCKED_ITEM_OVERRIDDEN", "message": "web overrides it"},
					map[string]any{"rule": "HOOK_SCRIPT_MISSING", "message": "no hook script\x1b[31m"},
				}})
		}
	})

	_, err := run(t, "repository", "add", "https://github.com/korurlabs/kara.git")

	want := "Skills API answered 422 KAY_CFG_001: Composition breaks a rule\n" +
		"  .agents/rules/style.md: LOCKED_ITEM_OVERRIDDEN: web overrides it\n" +
		"  HOOK_SCRIPT_MISSING: no hook script"
	if err == nil || err.Error() != want {
		t.Fatalf("err = %q, want %q", err, want)
	}
	if !client.IsCode(err, "KAY_CFG_001") {
		t.Fatalf("the refusal is not kept: %v", err)
	}
}

func TestAdd_anOtherRefusalIsReturnedAsItIs(t *testing.T) {
	fake := setup(t)
	fake.set(func(f *fakeRepositories) {
		f.answer = func(map[string]any) (int, map[string]any) {
			return refused(http.StatusBadRequest, "GEN_API_001", "Invalid request", map[string]any{"remoteUrl": "not a git remote"})
		}
	})

	_, err := run(t, "repository", "add", "nonsense")

	want := "Skills API answered 400 GEN_API_001: Invalid request"
	if err == nil || err.Error() != want {
		t.Fatalf("err = %q, want %q", err, want)
	}
}

func TestExplainRefusal_leavesAnErrorThatIsNoAPIErrorAlone(t *testing.T) {
	plain := errors.New("connection refused")

	if got := explainRefusal(plain); got != plain {
		t.Fatalf("got %v", got)
	}
}
