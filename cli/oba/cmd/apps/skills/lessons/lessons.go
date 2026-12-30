// Package lessons builds the oba skills lessons commands: propose, list, show, remove and import the
// lessons of a repository and of its organization, and record a recurrence of one, with the
// machine token.
package lessons

import (
	"context"
	"errors"
	"fmt"
	"os"
	"strings"
	"time"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/lessons"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// listTimeout bounds the read of a list typed by hand, every page and restart together: it waits
// longer for Skills than a session start does, but a Skills that keeps answering never holds it
// without end.
const listTimeout = 60 * time.Second

type lessonsOptions struct {
	title       string
	bodyFile    string
	repoWide    bool
	session     string
	search      string
	source      string
	url         string
	excerptFile string
}

var lessonsOpts lessonsOptions

// NewCmd builds the oba skills lessons command.
func NewCmd() *cobra.Command {
	lessonsOpts = lessonsOptions{}
	var lessonsCmd = &cobra.Command{
		Use:   "lessons",
		Short: "Read and record the lessons of this repository and organization in Skills",
		Long: `Lessons are standing rules kept in Skills, for one repository or the whole organization. A
checkout gets its repository's approved lessons plus the organization-wide ones.

Reading rule for agents: the title is the rule and the body holds the rest. Before a complex task
run ` + "`oba skills lessons list --search <topic>`" + ` or read .skills/lessons.md. After a user correction search
first: when a lesson already states the rule run ` + "`oba skills lessons recur <id>`" + `, else
` + "`oba skills lessons add`" + `. Run ` + "`oba skills lessons show <id>`" + ` for the full text of one lesson, and
` + "`oba skills lessons remove <id>`" + ` when a lesson is wrong or obsolete.

The commands use the machine token. A lesson they add waits for a person to approve it in the
Skills app, where lessons are also edited; until then no session gets it, and list and show do not
find it.`,
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error { return cmd.Help() },
	}

	var lessonsAddCmd = &cobra.Command{
		Use:   "add --title <rule> --body-file <path> [--source <source> --url <url> --excerpt-file <path>] [--repo-wide] [--session <id>]",
		Short: "Propose a lesson after a user correction",
		Long: `Proposes a lesson and prints its id and web URL. The title is the rule as a sentence (1 to 300
characters); the file says what went wrong, why, and the correct approach (1 to 4000 characters).
The lesson waits for a person to approve it in the Skills app; until then no session gets it, and
list and show do not find it.

--source, --url and --excerpt-file name the correction the lesson comes from, all three or none,
for the person who approves it; sessions never get them. The source is PLAN_CHANGES_REQUESTED,
PR_REVIEW, CI_FAILURE or HUMAN_CORRECTION; the URL links the correction over https, on github.com
or on the host of the ticket URL template of one of the organization's repositories in Skills; the
file holds the correction's own words (1 to 2000 characters).

Without --repo-wide the lesson belongs to this checkout's repository; with it, to the organization.
The session is --session, else the session of the Claude Code process that runs the command, else
the only live session of this checkout; with none known the lesson has no session link.`,
		Args: cobra.NoArgs,
		RunE: runLessonsAdd,
	}

	var lessonsRecurCmd = &cobra.Command{
		Use:   "recur <id> --source <source> --url <url> --excerpt-file <path> [--session <id>]",
		Short: "Record that a correction met an approved lesson again",
		Long: `Records one more correction that an approved lesson already states, so that the people who
approve lessons see how often its rule is missed. The lesson's text does not change. Search first
with ` + "`oba skills lessons list --search <topic>`" + `; when no lesson states the rule, propose one with
` + "`oba skills lessons add`" + ` instead.

--source, --url and --excerpt-file are required and take what they take in add. The session is
chosen as in add. Only an approved lesson of the organization takes a recurrence; any other id is
not found. --json prints the id of the recorded recurrence.`,
		Args: cobra.ExactArgs(1),
		RunE: runLessonsRecur,
	}

	var lessonsListCmd = &cobra.Command{
		Use:   "list [--search <topic>]",
		Short: "List the lessons of this checkout, or search their full text",
		Long: `Lists every lesson of this checkout's repository and every organization-wide one, newest first,
as - <id> <title> lines. --search keeps at most the 100 newest of those whose title or text holds
the topic and prints the text under each title. --json prints the rows as one JSON array.`,
		Args: cobra.NoArgs,
		RunE: runLessonsList,
	}

	var lessonsShowCmd = &cobra.Command{
		Use:   "show <id>",
		Short: "Print a lesson with its full text",
		Args:  cobra.ExactArgs(1),
		RunE:  runLessonsShow,
	}

	var lessonsRemoveCmd = &cobra.Command{
		Use:   "remove <id>",
		Short: "Delete a lesson for good",
		Long:  "Deletes a lesson; there is no history to restore it from. Only its author, an ADMIN or an OWNER may.",
		Args:  cobra.ExactArgs(1),
		RunE:  runLessonsRemove,
	}

	var lessonsImportCmd = &cobra.Command{
		Use:   "import <file> [--repo-wide]",
		Short: "Add the lessons of a markdown file",
		Long: `Splits the file at lines that start "### " outside code fences: the heading is the title and the
lines up to the next heading are the text. What stands before the first heading is ignored.

Each lesson is proposed to this checkout's repository, or with --repo-wide to the organization,
and waits for a person to approve it in the Skills app, as with add. A title that already exists
in that scope among the approved lessons is skipped, so the import can run again once they are
approved; run again before that, it proposes the waiting titles a second time. The whole file is
refused, before anything is sent, when a lesson breaks a limit. It prints the created and skipped
counts and leaves the file in place.`,
		Args: cobra.ExactArgs(1),
		RunE: runLessonsImport,
	}

	add := lessonsAddCmd.Flags()
	add.StringVar(&lessonsOpts.title, "title", "", "the rule as a sentence, 1 to 300 characters")
	add.StringVar(&lessonsOpts.bodyFile, "body-file", "", "file that says what went wrong, why, and the correct approach")
	add.BoolVar(&lessonsOpts.repoWide, "repo-wide", false, "apply the lesson to the whole organization")
	add.StringVar(&lessonsOpts.session, "session", "", "Claude Code session id that records the lesson")
	addEvidenceFlags(lessonsAddCmd)
	recur := lessonsRecurCmd.Flags()
	recur.StringVar(&lessonsOpts.session, "session", "", "Claude Code session id that met the lesson again")
	addEvidenceFlags(lessonsRecurCmd)
	list := lessonsListCmd.Flags()
	list.StringVar(&lessonsOpts.search, "search", "", "topic to find in the title or text")
	lessonsImportCmd.Flags().BoolVar(&lessonsOpts.repoWide, "repo-wide", false, "add the lessons to the whole organization")
	lessonsCmd.AddCommand(lessonsAddCmd, lessonsRecurCmd, lessonsListCmd, lessonsShowCmd, lessonsRemoveCmd, lessonsImportCmd)
	return lessonsCmd
}

// addEvidenceFlags adds the flags that name a correction, which add and recur share.
func addEvidenceFlags(cmd *cobra.Command) {
	flags := cmd.Flags()
	flags.StringVar(&lessonsOpts.source, "source", "", "the kind of correction: "+strings.Join(lessons.Sources, ", "))
	flags.StringVar(&lessonsOpts.url, "url", "", "https link to the correction, on github.com or a ticket host of the organization's repositories")
	flags.StringVar(&lessonsOpts.excerptFile, "excerpt-file", "", "file with the correction's own words, 1 to 2000 characters")
}

func runLessonsAdd(cmd *cobra.Command, _ []string) error {
	title := strings.TrimSpace(lessonsOpts.title)
	if err := lessons.CheckTitle(title); err != nil {
		return err
	}
	if lessonsOpts.bodyFile == "" {
		return errors.New("pass --body-file <path>: what went wrong, why, and the correct approach")
	}
	raw, err := os.ReadFile(lessonsOpts.bodyFile) // #nosec G304 -- the file the user names
	if err != nil {
		return fmt.Errorf("read the lesson text: %w", err)
	}
	body := strings.TrimSpace(string(raw))
	if err := lessons.CheckBody(body); err != nil {
		return err
	}
	evidence, err := lessons.ReadEvidence(lessonsOpts.source, lessonsOpts.url, lessonsOpts.excerptFile)
	if err != nil {
		return err
	}
	checkout, remote, err := lessons.Checkout()
	if err != nil {
		return err
	}
	session, err := lessons.Session(cmd.ErrOrStderr(), checkout, lessonsOpts.session)
	if err != nil {
		return err
	}
	api, err := lessons.Client(cmd.Context())
	if err != nil {
		return err
	}
	request := client.LessonRequest{
		RemoteURL: remote, Title: title, Body: body, RepoWide: lessonsOpts.repoWide, ClaudeSessionID: session,
	}
	if evidence != nil {
		request.Source, request.URL, request.Excerpt = evidence.Source, evidence.URL, evidence.Excerpt
	}
	created, err := api.AddLesson(cmd.Context(), request)
	if err != nil {
		return err
	}
	w := cmd.OutOrStdout()
	_, _ = fmt.Fprintf(w, "Lesson %s: %s\n", guardrail.OneLine(created.ID), guardrail.OneLine(created.URL))
	_, _ = fmt.Fprintln(w, "It waits for a person to approve it in Skills; sessions get it only then.")
	return nil
}

func runLessonsRecur(cmd *cobra.Command, args []string) error {
	evidence, err := lessons.ReadEvidence(lessonsOpts.source, lessonsOpts.url, lessonsOpts.excerptFile)
	if err != nil {
		return err
	}
	if evidence == nil {
		return errors.New("pass --source, --url and --excerpt-file: the correction that met the lesson again")
	}
	checkout, _, err := lessons.Checkout()
	if err != nil {
		return err
	}
	session, err := lessons.Session(cmd.ErrOrStderr(), checkout, lessonsOpts.session)
	if err != nil {
		return err
	}
	api, err := lessons.Client(cmd.Context())
	if err != nil {
		return err
	}
	created, err := api.AddLessonEvidence(cmd.Context(), args[0], client.LessonEvidence{
		Source: evidence.Source, URL: evidence.URL, Excerpt: evidence.Excerpt, ClaudeSessionID: session,
	})
	if err != nil {
		return err
	}
	if jsonout.Enabled() {
		return jsonresult.SetValue(created)
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Recorded a recurrence of lesson %s.\n", args[0])
	return nil
}

func runLessonsList(cmd *cobra.Command, _ []string) error {
	searching := cmd.Flags().Changed("search")
	topic := strings.TrimSpace(lessonsOpts.search)
	if searching {
		if err := lessons.CheckSearch(topic); err != nil {
			return err
		}
	}
	_, remote, err := lessons.Checkout()
	if err != nil {
		return err
	}
	api, err := lessons.Client(cmd.Context())
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(cmd.Context(), listTimeout)
	defer cancel()
	var rows []client.Lesson
	if searching {
		rows, err = api.SearchLessons(ctx, remote, topic)
	} else {
		rows, err = api.Lessons(ctx, remote)
	}
	if err != nil {
		return err
	}
	w := cmd.OutOrStdout()
	if jsonout.Enabled() {
		// An array also when there are none, so that a script never reads null.
		if rows == nil {
			rows = []client.Lesson{}
		}
		return jsonresult.SetValue(rows)
	}
	if len(rows) == 0 {
		_, _ = fmt.Fprintln(w, "No lessons found.")
		return nil
	}
	// Lessons are written by agents and people through Skills, so their text may carry terminal
	// escape sequences or bidi overrides; --json above keeps the values as Skills sent them.
	for _, row := range rows {
		_, _ = fmt.Fprintf(w, "- %s %s\n", guardrail.OneLine(row.ID), guardrail.OneLine(row.Title))
		if row.Body != "" {
			_, _ = fmt.Fprintf(w, "  %s\n\n", strings.ReplaceAll(guardrail.Sanitize(row.Body), "\n", "\n  "))
		}
	}
	return nil
}

func runLessonsShow(cmd *cobra.Command, args []string) error {
	api, err := lessons.Client(cmd.Context())
	if err != nil {
		return err
	}
	lesson, err := api.LessonByID(cmd.Context(), args[0])
	if err != nil {
		return err
	}
	// Every field comes from Skills and is cleaned as in list; --json prints the lesson as sent.
	w := cmd.OutOrStdout()
	repository := "Organization-wide"
	if lesson.Repository != nil {
		repository = lesson.Repository.Name
	}
	_, _ = fmt.Fprintf(w, "%s\n\nRepository: %s\nAuthor: %s\nUpdated: %s\n", guardrail.OneLine(lesson.Title),
		guardrail.OneLine(repository), guardrail.OneLine(lesson.User.Name), guardrail.OneLine(lesson.UpdatedAt))
	if lesson.ClaudeSessionID != "" {
		_, _ = fmt.Fprintf(w, "Session: %s\n", guardrail.OneLine(lesson.ClaudeSessionID))
	}
	_, _ = fmt.Fprintf(w, "\n%s\n", guardrail.Sanitize(lesson.Body))
	return nil
}

func runLessonsRemove(cmd *cobra.Command, args []string) error {
	api, err := lessons.Client(cmd.Context())
	if err != nil {
		return err
	}
	if err := api.RemoveLesson(cmd.Context(), args[0]); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Lesson %s removed.\n", args[0])
	return nil
}

func runLessonsImport(cmd *cobra.Command, args []string) error {
	raw, err := os.ReadFile(args[0]) // #nosec G304 -- the file the user names
	if err != nil {
		return fmt.Errorf("read the lessons file: %w", err)
	}
	blocks := lessons.Split(string(raw))
	if len(blocks) == 0 {
		return fmt.Errorf("%s has no line that starts \"### \", so it holds no lesson", args[0])
	}
	_, remote, err := lessons.Checkout()
	if err != nil {
		return err
	}
	api, err := lessons.Client(cmd.Context())
	if err != nil {
		return err
	}
	result, err := lessons.Import(cmd.Context(), api, remote, lessonsOpts.repoWide, blocks)
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created %d, skipped %d.\n", result.Created, result.Skipped)
	return err
}
