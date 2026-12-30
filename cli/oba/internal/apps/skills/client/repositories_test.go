package client

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"reflect"
	"strings"
	"testing"
)

func TestCreateRepository_postsTheRemoteAndNameAndKeepsTheAnswer(t *testing.T) {
	var sent map[string]any
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost || r.URL.Path != "/skills/repositories" ||
			r.Header.Get("Content-Type") != "application/json" || r.Header.Get(HeaderOrganizationID) != "org-1" ||
			r.Header.Get("Authorization") != "Bearer jwt" {
			t.Errorf("%s %s headers %v", r.Method, r.URL.Path, r.Header)
		}
		if err := json.NewDecoder(r.Body).Decode(&sent); err != nil {
			t.Error(err)
		}
		w.WriteHeader(http.StatusCreated)
		_, _ = w.Write([]byte(`{"success":true,"data":{
			"repository":{"id":"r1","name":"Kara","remoteUrl":"https://github.com/korurlabs/kara.git","status":"ACTIVE"},
			"release":{"id":"rel1","repositoryId":"r1","number":1,"manifestSha256":"abc","fileCount":12,"keyId":"k1"}}}`))
	}))
	defer server.Close()
	api := New(server.URL, "org-1", tokenFunc)

	got, err := api.CreateRepository(context.Background(), "https://github.com/korurlabs/kara.git", "Kara", nil)

	if err != nil {
		t.Fatal(err)
	}
	if want := map[string]any{"remoteUrl": "https://github.com/korurlabs/kara.git", "name": "Kara"}; !reflect.DeepEqual(sent, want) {
		t.Errorf("body = %v, want %v", sent, want)
	}
	if got.Repository != (Repository{ID: "r1", Name: "Kara", RemoteURL: "https://github.com/korurlabs/kara.git", Status: "ACTIVE"}) {
		t.Errorf("repository = %+v", got.Repository)
	}
	if got.Release.Number != 1 || got.Release.FileCount != 12 || got.Release.RepositoryID != "r1" {
		t.Errorf("release = %+v", got.Release)
	}
	var raw map[string]map[string]any
	if err := json.Unmarshal(got.Answer, &raw); err != nil || raw["release"]["keyId"] != "k1" {
		t.Errorf("answer = %s, err = %v", got.Answer, err)
	}
}

func TestCreateRepository_omitsAnEmptyName(t *testing.T) {
	var sent map[string]any
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewDecoder(r.Body).Decode(&sent)
		_, _ = w.Write([]byte(`{"success":true,"data":{"repository":{},"release":{}}}`))
	}))
	defer server.Close()
	api := New(server.URL, "org-1", tokenFunc)

	if _, err := api.CreateRepository(context.Background(), "https://github.com/o/n.git", "", nil); err != nil {
		t.Fatal(err)
	}
	if want := map[string]any{"remoteUrl": "https://github.com/o/n.git"}; !reflect.DeepEqual(sent, want) {
		t.Errorf("body = %v, want %v", sent, want)
	}
}

func TestCreateRepository_postsThePacksInTheOrderGivenAtTheRoot(t *testing.T) {
	var sent map[string]any
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewDecoder(r.Body).Decode(&sent)
		_, _ = w.Write([]byte(`{"success":true,"data":{"repository":{},"release":{}}}`))
	}))
	defer server.Close()
	api := New(server.URL, "org-1", tokenFunc)

	if _, err := api.CreateRepository(context.Background(), "https://github.com/o/n.git", "N", []string{"p2", "p1"}); err != nil {
		t.Fatal(err)
	}

	want := map[string]any{
		"remoteUrl": "https://github.com/o/n.git",
		"name":      "N",
		"packs":     []any{map[string]any{"packId": "p2"}, map[string]any{"packId": "p1"}},
	}
	if !reflect.DeepEqual(sent, want) {
		t.Errorf("body = %v, want %v", sent, want)
	}
}

func TestCreateRepository_aRefusalKeepsItsCodeAndErrorValues(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusConflict)
		_, _ = w.Write([]byte(`{"success":false,"error":{"code":"KAY_VAL_019","message":"exists","errorValues":{"repositoryId":"r9","status":"ACTIVE"}}}`))
	}))
	defer server.Close()
	api := New(server.URL, "org-1", tokenFunc)

	_, err := api.CreateRepository(context.Background(), "https://github.com/o/n.git", "", nil)

	if !IsCode(err, CodeRepositoryExists) {
		t.Fatalf("err = %v", err)
	}
	var apiErr *APIError
	if !errors.As(err, &apiErr) || apiErr.ErrorValues["repositoryId"] != "r9" {
		t.Fatalf("error values lost: %v", err)
	}
}

func TestRepositoryCreated_unmarshalRejectsAMalformedAnswer(t *testing.T) {
	var out RepositoryCreated
	if err := json.Unmarshal([]byte(`{"repository":"x"}`), &out); err == nil {
		t.Fatal("a repository that is no object was accepted")
	}
}

func TestRepositoryCodes_matchSkills(t *testing.T) {
	if CodeRepositoryExists != "KAY_VAL_019" || CodeNothingApproved != "KAY_CFG_038" || CodeNotFound != "KAY_NF_001" ||
		CodePackNameTaken != "KAY_CFG_008" || CodeCompositionInvalid != "KAY_CFG_001" || CodePathConflict != "KAY_CFG_003" {
		t.Fatalf("codes = %q, %q", CodeRepositoryExists, CodeNothingApproved)
	}
}

func TestRepositoryPacks_readsThePackListOfTheRepository(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet || r.URL.Path != "/skills/repositories/r1/packs" || r.Header.Get(HeaderOrganizationID) != "org-1" {
			t.Errorf("%s %s headers %v", r.Method, r.URL.Path, r.Header)
		}
		_, _ = w.Write([]byte(`{"success":true,"data":{"repositoryId":"r1","release":null,"packs":[
			{"id":"p1","name":"base","required":true,"rootPath":null},{"id":"p2","name":"kagi","required":false,"rootPath":"projects/kagi"}]}}`))
	}))
	defer server.Close()

	got, err := New(server.URL, "org-1", tokenFunc).RepositoryPacks(context.Background(), "r1")

	want := RepositoryPacks{RepositoryID: "r1", Packs: []RepositoryPackEntry{
		{ID: "p1", Name: "base", Required: true}, {ID: "p2", Name: "kagi", RootPath: "projects/kagi"}}}
	if err != nil || !strings.Contains(string(got.Answer), `"projects/kagi"`) {
		t.Fatalf("packs = %+v, err = %v", got, err)
	}
	if got.Answer = nil; !reflect.DeepEqual(got, want) {
		t.Fatalf("packs = %+v, want %+v", got, want)
	}
}

func TestReplaceRepositoryPacks_putsTheItemsInOrderAndAnEmptyListForNil(t *testing.T) {
	folder := "apps/web"
	cases := []struct {
		items []RepositoryPackItem
		want  string
	}{
		{[]RepositoryPackItem{{PackID: "p2"}, {PackID: "p1", RootPath: &folder}},
			`{"packs":[{"packId":"p2","rootPath":null},{"packId":"p1","rootPath":"apps/web"}]}`},
		{nil, `{"packs":[]}`},
	}
	for _, tc := range cases {
		var sent []byte
		server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if r.Method != http.MethodPut || r.URL.Path != "/skills/repositories/r1/packs" {
				t.Errorf("%s %s", r.Method, r.URL.Path)
			}
			sent, _ = io.ReadAll(r.Body)
			_, _ = w.Write([]byte(`{"success":true,"data":{"repositoryId":"r1","packs":[],"release":{"number":4}}}`))
		}))

		got, err := New(server.URL, "org-1", tokenFunc).ReplaceRepositoryPacks(context.Background(), "r1", tc.items)

		server.Close()
		if err != nil || got.Release == nil || got.Release.Number != 4 {
			t.Fatalf("answer = %+v, err = %v", got, err)
		}
		if string(sent) != tc.want {
			t.Errorf("body = %s, want %s", sent, tc.want)
		}
	}
}
