package delivery

import (
	"context"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

func TestFetchLessonTitles_aFirstContactNamesEveryLesson(t *testing.T) {
	source := &fakeLessons{lessons: []client.Lesson{lessonAt("One", "2026-10-01T10:00:00Z", false), lessonAt("Two\nlines", "2026-10-02T10:00:00Z", false)}, etag: `"e1"`}

	update, err := FetchLessonTitles(context.Background(), source, "remote", LessonsMark{})

	if err != nil || update == nil {
		t.Fatalf("update = %+v, err = %v", update, err)
	}
	if strings.Join(update.Changed, "|") != "One|Two lines" || update.ETag != `"e1"` || update.SeenAt != "2026-10-02T10:00:00Z" {
		t.Fatalf("update = %+v", update)
	}
	if source.asked[0] != "remote||" {
		t.Fatalf("asked = %v", source.asked)
	}
}

func TestFetchLessonTitles_afterAContactOnlyChangedLessonsAreNamedAndA304IsNil(t *testing.T) {
	mark := LessonsMark{ETag: `"e1"`, SeenAt: "2026-10-02T10:00:00Z"}
	source := &fakeLessons{lessons: []client.Lesson{lessonAt("Old", "2026-10-01T10:00:00Z", false), lessonAt("New", "2026-10-03T10:00:00Z", true)}, etag: `"e2"`}

	update, err := FetchLessonTitles(context.Background(), source, "remote", mark)

	if err != nil || update == nil || strings.Join(update.Changed, "|") != "New" {
		t.Fatalf("update = %+v, err = %v", update, err)
	}
	if source.asked[0] != `remote|"e1"|2026-10-02T10:00:00Z` {
		t.Fatalf("asked = %v", source.asked)
	}
	if update, err := FetchLessonTitles(context.Background(), &fakeLessons{notModified: true}, "remote", mark); err != nil || update != nil {
		t.Fatalf("a 304 gave update = %+v, err = %v", update, err)
	}
}

func TestFetchLessonTitles_anEmptyLastAnswerNamesEveryLessonThatCameSince(t *testing.T) {
	source := &fakeLessons{lessons: []client.Lesson{lessonAt("First", "2026-10-05T10:00:00Z", false)}, etag: `"e2"`}

	update, err := FetchLessonTitles(context.Background(), source, "remote", LessonsMark{ETag: `"e1"`})

	if err != nil || update == nil || strings.Join(update.Changed, "|") != "First" {
		t.Fatalf("update = %+v, err = %v", update, err)
	}
}

func TestStoreLessonsMark_keepsOtherCheckoutsAndNeverMovesTheSeenTimeBack(t *testing.T) {
	isolateConfig(t)
	one, two := &Checkout{Root: filepath.Join(t.TempDir(), "one")}, &Checkout{Root: filepath.Join(t.TempDir(), "two")}
	ctx := context.Background()
	if mark, err := one.LessonsMark(); err != nil || mark != (LessonsMark{}) {
		t.Fatalf("a checkout never named a lesson has mark %+v, err = %v", mark, err)
	}

	if err := one.StoreLessonsMark(ctx, LessonsUpdate{ETag: `"e2"`, SeenAt: "2026-10-05T10:00:00Z"}); err != nil {
		t.Fatal(err)
	}
	if err := two.StoreLessonsMark(ctx, LessonsUpdate{ETag: `"e9"`, SeenAt: "2026-10-09T10:00:00Z"}); err != nil {
		t.Fatal(err)
	}
	// An older answer stored last keeps its ETag, so the next start asks again, but not its time.
	if err := one.StoreLessonsMark(ctx, LessonsUpdate{ETag: `"e1"`, SeenAt: "2026-10-01T10:00:00Z"}); err != nil {
		t.Fatal(err)
	}

	if mark, err := one.LessonsMark(); err != nil || mark != (LessonsMark{ETag: `"e1"`, SeenAt: "2026-10-05T10:00:00Z"}) {
		t.Fatalf("one = %+v, err = %v", mark, err)
	}
	if mark, err := two.LessonsMark(); err != nil || mark != (LessonsMark{ETag: `"e9"`, SeenAt: "2026-10-09T10:00:00Z"}) {
		t.Fatalf("two = %+v, err = %v", mark, err)
	}
	path, err := LessonsSeenPath()
	if err != nil {
		t.Fatal(err)
	}
	if info, err := os.Stat(path); err != nil || info.Mode().Perm() != 0o600 {
		t.Fatalf("mode = %v, err = %v", info, err)
	}
	for _, c := range []*Checkout{one, two} {
		if _, err := os.Stat(c.Root); !os.IsNotExist(err) {
			t.Fatalf("the mark wrote into the checkout %s: %v", c.Root, err)
		}
	}
}

func TestLessonsMark_aDamagedFileGivesNoMarkWithTheErrorAndIsReplaced(t *testing.T) {
	isolateConfig(t)
	path, err := LessonsSeenPath()
	if err != nil {
		t.Fatal(err)
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(path, []byte("{not json"), 0o600); err != nil {
		t.Fatal(err)
	}
	c := &Checkout{Root: "/work/demo"}

	mark, err := c.LessonsMark()
	if mark != (LessonsMark{}) || err == nil || !strings.Contains(err.Error(), "is damaged") {
		t.Fatalf("mark = %+v, err = %v", mark, err)
	}
	if err := c.StoreLessonsMark(context.Background(), LessonsUpdate{ETag: `"e1"`, SeenAt: "2026-10-01T10:00:00Z"}); err != nil {
		t.Fatal(err)
	}
	if mark, err := c.LessonsMark(); err != nil || mark.ETag != `"e1"` {
		t.Fatalf("after the store: mark = %+v, err = %v", mark, err)
	}
}
