package client

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"reflect"
	"strings"
	"testing"
)

func TestPacks_listsThePacksOfTheOrganization(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet || r.URL.Path != "/skills/packs" || r.Header.Get(HeaderOrganizationID) != "org-1" ||
			r.Header.Get("Authorization") != "Bearer jwt" {
			t.Errorf("%s %s headers %v", r.Method, r.URL.Path, r.Header)
		}
		_, _ = w.Write([]byte(`{"success":true,"data":[
			{"id":"p1","name":"base","description":null,"parentPackId":null,"currentVersionId":"v1","required":true,"mountPaths":[],"createdAt":"2026-10-23T09:15:00Z","updatedAt":"2026-10-23T09:15:00Z"},
			{"id":"p2","name":"web","description":"Web rules","parentPackId":"p1","currentVersionId":null,"required":false,"mountPaths":["apps/web"]}]}`))
	}))
	defer server.Close()
	api := New(server.URL, "org-1", tokenFunc)

	packs, err := api.Packs(context.Background())

	if err != nil {
		t.Fatal(err)
	}
	want := []Pack{
		{ID: "p1", Name: "base", CurrentVersionID: "v1", Required: true, MountPaths: []string{},
			CreatedAt: "2026-10-23T09:15:00Z", UpdatedAt: "2026-10-23T09:15:00Z"},
		{ID: "p2", Name: "web", Description: "Web rules", ParentPackID: "p1", MountPaths: []string{"apps/web"}},
	}
	if !reflect.DeepEqual(packs, want) {
		t.Errorf("packs = %+v, want %+v", packs, want)
	}
}

func TestSetPackRequired_sendsTheFlagAndDecodesTheReleaseCount(t *testing.T) {
	for _, required := range []bool{true, false} {
		var sent map[string]any
		server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if r.Method != http.MethodPut || r.URL.Path != "/skills/packs/p1/required" ||
				r.Header.Get("Content-Type") != "application/json" || r.Header.Get(HeaderOrganizationID) != "org-1" {
				t.Errorf("%s %s headers %v", r.Method, r.URL.Path, r.Header)
			}
			if err := json.NewDecoder(r.Body).Decode(&sent); err != nil {
				t.Error(err)
			}
			_ = json.NewEncoder(w).Encode(map[string]any{"success": true,
				"data": map[string]any{"packId": "p1", "required": required, "releaseCount": 3}})
		}))
		api := New(server.URL, "org-1", tokenFunc)

		result, err := api.SetPackRequired(context.Background(), "p1", required)

		server.Close()
		if err != nil {
			t.Fatal(err)
		}
		if !reflect.DeepEqual(sent, map[string]any{"required": required}) {
			t.Errorf("body = %v, want only required=%v", sent, required)
		}
		if result != (PackRequired{PackID: "p1", Required: required, ReleaseCount: 3}) {
			t.Errorf("result = %+v", result)
		}
	}
}

func TestRefusalViolations_readsTheViolationsOfARefusal(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusUnprocessableEntity)
		_, _ = w.Write([]byte(`{"success":false,"error":{"code":"KAY_CFG_031","message":"overridden","errorValues":{"violations":[
			{"path":".agents/rules/style.md","rule":"LOCKED_ITEM_OVERRIDDEN","message":"web overrides it","ownerIds":["p1","p2"]},
			{"rule":"HOOK_SCRIPT_MISSING","message":"no hook script","repositoryId":"r1"},
			"not an object"]}}}`))
	}))
	defer server.Close()
	api := New(server.URL, "org-1", tokenFunc)

	_, err := api.SetPackRequired(context.Background(), "p1", true)

	want := []Violation{
		{Path: ".agents/rules/style.md", Rule: "LOCKED_ITEM_OVERRIDDEN", Message: "web overrides it", OwnerIDs: []string{"p1", "p2"}},
		{Rule: "HOOK_SCRIPT_MISSING", Message: "no hook script", RepositoryID: "r1"},
	}
	if got := RefusalViolations(err); !reflect.DeepEqual(got, want) {
		t.Errorf("violations = %+v, want %+v", got, want)
	}
	if got := RefusalViolations(errors.New("offline")); got != nil {
		t.Errorf("violations of a network error = %+v, want none", got)
	}
}

func TestWithViolations_wrapsARefusalWithViolationsAndKeepsTheRest(t *testing.T) {
	withViolations := &APIError{Status: 422, Code: "KAY_CFG_001", Message: "broken",
		ErrorValues: map[string]any{"violations": []any{map[string]any{"rule": "R", "message": "m"}}}}
	without := &APIError{Status: 409, Code: "KAY_VAL_019", Message: "exists"}

	var refusal *Refusal
	if err := WithViolations(withViolations); !errors.As(err, &refusal) || len(refusal.Violations) != 1 ||
		!errors.Is(err, withViolations) || err.Error() != "Skills API answered 422 KAY_CFG_001: broken\n  R: m" {
		t.Fatalf("err = %v", err)
	}
	if err := WithViolations(without); err != error(without) {
		t.Fatalf("an error without violations was wrapped: %v", err)
	}
	plain := errors.New("plain")
	if err := WithViolations(plain); err != plain {
		t.Fatalf("a plain error was wrapped: %v", err)
	}
}

func TestCreatePack_sendsNullForAnEmptyDescriptionAndParent(t *testing.T) {
	cases := []struct {
		description, parent string
		want                map[string]any
	}{
		{"", "", map[string]any{"name": "web", "description": nil, "parentPackId": nil}},
		{"Web rules", "p1", map[string]any{"name": "web", "description": "Web rules", "parentPackId": "p1"}},
	}
	for _, tc := range cases {
		var sent map[string]any
		server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if r.Method != http.MethodPost || r.URL.Path != "/skills/packs" || r.Header.Get(HeaderOrganizationID) != "org-1" {
				t.Errorf("%s %s headers %v", r.Method, r.URL.Path, r.Header)
			}
			if err := json.NewDecoder(r.Body).Decode(&sent); err != nil {
				t.Error(err)
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"success":true,"data":{"id":"p2","name":"web","parentPackId":"p1","required":false}}`))
		}))
		api := New(server.URL, "org-1", tokenFunc)

		created, err := api.CreatePack(context.Background(), "web", tc.description, tc.parent)

		server.Close()
		if err != nil {
			t.Fatal(err)
		}
		if !reflect.DeepEqual(sent, tc.want) {
			t.Errorf("body = %v, want %v", sent, tc.want)
		}
		if created.Pack.ID != "p2" || created.Pack.ParentPackID != "p1" || !strings.Contains(string(created.Answer), `"required":false`) {
			t.Errorf("created = %+v", created)
		}
	}
}
