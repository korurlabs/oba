package agentreview

import (
	"bytes"
	"encoding/json"
	"errors"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	reviewsRoute = "POST /skills/delivery/agent-reviews"
	headSHA      = "0123456789abcdef0123456789abcdef01234567"
	reviewURL    = "https://github.com/korurlabs/sandbox/pull/12#pullrequestreview-77"
	postedJSON   = `{"success":true,"data":{"reviewId":77,"state":"APPROVED","url":"` + reviewURL + `"}}`
	machineToken = "kyt_reviewer_machine"
)

// TestPostSendsTheReviewAndPrintsItsLink checks that post sends the flags and the body file as the
// contract's JSON, with the machine token and no organization header, prints the review's link,
// and keeps Skills' answer for --json.
func TestPostSendsTheReviewAndPrintsItsLink(t *testing.T) {
	api := newAPI(t)
	api.Respond(reviewsRoute, http.StatusCreated, postedJSON)
	body := writeFile(t, "review.md", "Looks right.\n")
	flush := captureJSON(t)

	out, _, err := run(t, "", "--repository", "korurlabs/sandbox", "--number", "12", "--head-sha", headSHA,
		"--event", "APPROVE", "--body-file", body)
	if err != nil {
		t.Fatal(err)
	}
	if want := "Review 77 posted (APPROVED): " + reviewURL + "\n"; out != want {
		t.Errorf("output = %q, want %q", out, want)
	}
	req := api.Request(reviewsRoute)
	want := `{"repository":"korurlabs/sandbox","number":12,"headSha":"` + headSHA + `","event":"APPROVE","body":"Looks right.\n"}`
	if req.Body != want {
		t.Errorf("body = %s\nwant   %s", req.Body, want)
	}
	if req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["url"] != reviewURL || got["reviewId"] != float64(77) {
		t.Errorf("--json = %v (%v)", got, err)
	}
}

// TestPostPrintsAutoMergeWhenSkillsReportsIt checks that the success line ends with the auto-merge
// result when Skills' answer carries one; without it, as an older Skills answers, the line is
// unchanged (see TestPostSendsTheReviewAndPrintsItsLink).
func TestPostPrintsAutoMergeWhenSkillsReportsIt(t *testing.T) {
	api := newAPI(t)
	api.Respond(reviewsRoute, http.StatusCreated, `{"success":true,"data":{"reviewId":77,"state":"APPROVED","url":"`+
		reviewURL+`","autoMerge":"ENABLED"}}`)

	out, _, err := run(t, "Looks right.", "--repository", "korurlabs/sandbox", "--number", "12", "--head-sha", headSHA,
		"--event", "APPROVE", "--body-file", "-")
	if err != nil {
		t.Fatal(err)
	}
	if want := "Review 77 posted (APPROVED): " + reviewURL + " auto-merge: ENABLED\n"; out != want {
		t.Errorf("output = %q, want %q", out, want)
	}
}

// TestPostReadsTheBodyFromStdin checks that --body-file - sends the text piped on stdin.
func TestPostReadsTheBodyFromStdin(t *testing.T) {
	api := newAPI(t)
	api.Respond(reviewsRoute, http.StatusCreated, postedJSON)

	if _, _, err := run(t, "Fix main.go:12.\n", "--repository", "korurlabs/sandbox", "--number", "12",
		"--head-sha", headSHA, "--event", "REQUEST_CHANGES", "--body-file", "-"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request(reviewsRoute).Body; !strings.Contains(body, `"event":"REQUEST_CHANGES","body":"Fix main.go:12.\n"`) {
		t.Errorf("body = %s", body)
	}
}

// TestPostStopsWhenThePullRequestMovedOn checks that a 409 with an agent work code exits 4 with
// Skills' code and both heads on stderr, and that the post is sent once, never retried.
func TestPostStopsWhenThePullRequestMovedOn(t *testing.T) {
	api := newAPI(t)
	api.Respond(reviewsRoute, http.StatusConflict, `{"success":false,"error":{"code":"KAY_AGW_049",`+
		`"message":"The pull request moved on.","errorValues":{"headSha":"`+headSHA+`","currentHeadSha":"abc"}}}`)

	_, errOut, err := run(t, "Looks right.", "--repository", "korurlabs/sandbox", "--number", "12",
		"--head-sha", headSHA, "--event", "REQUEST_CHANGES", "--body-file", "-")
	if code := exitCode(err); code != exitReviewStale {
		t.Fatalf("exit %d (%v), want %d", code, err, exitReviewStale)
	}
	if want := "Error: KAY_AGW_049: The pull request moved on.\n  currentHeadSha: abc\n  headSha: " + headSHA + "\n"; errOut != want {
		t.Errorf("stderr = %q, want %q", errOut, want)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v, want one post", calls)
	}
}

// TestPostTreatsARefusedCallerAsRefusedNotStale checks that a 403 with an agent work code, a
// caller that is not the reviewer agent, exits 3 like any refusal and not 4, so a session does not
// read it as a pull request that moved on.
func TestPostTreatsARefusedCallerAsRefusedNotStale(t *testing.T) {
	api := newAPI(t)
	api.Respond(reviewsRoute, http.StatusForbidden, `{"success":false,"error":{"code":"KAY_AGW_045",`+
		`"message":"Only the reviewer agent may review plans, pull requests and config changes."}}`)

	_, _, err := run(t, "Looks right.", "--repository", "korurlabs/sandbox", "--number", "12",
		"--head-sha", headSHA, "--event", "REQUEST_CHANGES", "--body-file", "-")
	if code := exitCode(err); code != 3 {
		t.Fatalf("exit %d (%v), want 3", code, err)
	}
}

// TestPostRefusesBadFlagsBeforeAnyCall checks that a wrong event, COMMENT included since it gives
// no verdict, a wrong head, number or an empty body is refused before Skills is called, so a
// malformed review never reaches GitHub.
func TestPostRefusesBadFlagsBeforeAnyCall(t *testing.T) {
	cases := map[string]struct {
		number, sha, event, stdin, want string
	}{
		"event":          {"12", headSHA, "approve", "ok", "--event must be one of APPROVE, REQUEST_CHANGES"},
		"comment":        {"12", headSHA, "COMMENT", "ok", "--event must be one of APPROVE, REQUEST_CHANGES"},
		"upper-case sha": {"12", strings.ToUpper(headSHA), "REQUEST_CHANGES", "ok", "--head-sha must be"},
		"short sha":      {"12", headSHA[:7], "REQUEST_CHANGES", "ok", "--head-sha must be"},
		"number":         {"0", headSHA, "REQUEST_CHANGES", "ok", "--number must be"},
		"empty body":     {"12", headSHA, "REQUEST_CHANGES", " \n", "--body-file: stdin is empty"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			_, _, err := run(t, tc.stdin, "--repository", "korurlabs/sandbox", "--number", tc.number,
				"--head-sha", tc.sha, "--event", tc.event, "--body-file", "-")
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("got %v, want %q", err, tc.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

// newAPI starts a mock API on a laptop: OBA_API_URL points at the mock and SKILLS_RECORDER_TOKEN
// holds the reviewer agent's machine token. A stored sign-in and an OBA_TOKEN are there too, so a
// test sees that post sends neither.
func newAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	t.Setenv("SKILLS_RECORDER_TOKEN", machineToken)
	return api
}

// run runs "oba skills agent-review post" with args and stdin.
func run(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return runAgentReview(t, stdin, append([]string{"post"}, args...)...)
}

// runAgentReview runs "oba skills agent-review" with args and stdin.
func runAgentReview(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	group := &cobra.Command{Use: "skills"}
	group.AddCommand(NewCmd())
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(group)
	return clitest.RunCLI(t, root, stdin, append([]string{"skills", "agent-review"}, args...)...)
}

// writeFile writes content to name in a new temporary folder and returns its path.
func writeFile(t *testing.T, name, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), name)
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

// exitCode is the status the process would end with for err.
func exitCode(err error) int {
	var exitErr *exitcode.Error
	if errors.As(err, &exitErr) {
		return exitErr.Code
	}
	return client.ExitCode(err)
}

// captureJSON turns on --json output for the test and returns a function that flushes it.
func captureJSON(t *testing.T) func() string {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return func() string {
		if err := jsonout.Flush(); err != nil {
			t.Fatal(err)
		}
		return buf.String()
	}
}
