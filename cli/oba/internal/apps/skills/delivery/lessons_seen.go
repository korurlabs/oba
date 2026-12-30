package delivery

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
)

// LessonsMark is what this machine remembers of the lessons it named to the sessions of one
// checkout that is not cut over: the ETag and the newest updatedAt of Skills' last answer.
type LessonsMark struct {
	ETag   string `json:"etag,omitempty"`
	SeenAt string `json:"seenAt,omitempty"`
}

// lessonsSeen holds the mark of each checkout that is not cut over, by checkout root.
type lessonsSeen struct {
	Checkouts map[string]LessonsMark `json:"checkouts"`
}

// LessonsSeenPath is <user config dir>/oba/skills/lessons-seen.json, outside every checkout. A
// checkout that is not cut over still tracks its own agent config, and a file Skills wrote into it
// would show in git status and could be committed with it.
func LessonsSeenPath() (string, error) {
	base, err := os.UserConfigDir()
	if err != nil {
		return "", fmt.Errorf("find the user config directory: %w", err)
	}
	return filepath.Join(base, "oba", "skills", "lessons-seen.json"), nil
}

func loadLessonsSeen(path string) (lessonsSeen, error) {
	var seen lessonsSeen
	data, err := os.ReadFile(path) // #nosec G304 -- fixed path below the user config directory
	if errors.Is(err, fs.ErrNotExist) {
		return seen, nil
	}
	if err != nil {
		return seen, fmt.Errorf("read %s: %w", path, err)
	}
	if err := json.Unmarshal(data, &seen); err != nil {
		return lessonsSeen{}, fmt.Errorf("%s is damaged, so its lessons are named again as new; the next session start replaces it: %w", path, err)
	}
	return seen, nil
}

// LessonsMark is the checkout's mark; without one, the checkout's sessions were never named a
// lesson on this machine. A file that cannot be read gives no mark together with the error, so
// that the session still gets the titles.
func (c *Checkout) LessonsMark() (LessonsMark, error) {
	path, err := LessonsSeenPath()
	if err != nil {
		return LessonsMark{}, err
	}
	seen, err := loadLessonsSeen(path)
	return seen.Checkouts[c.Root], err
}

// FetchLessonTitles asks src for the lessons of remote for a checkout that is not cut over,
// conditionally on its mark. It answers nil when they did not change. Without a seen time every
// lesson counts as changed, a first contact above all: the session's context is the only place
// such a checkout gets the titles, since no file is written into it.
func FetchLessonTitles(ctx context.Context, src LessonSource, remote string, mark LessonsMark) (*LessonsUpdate, error) {
	return fetchLessons(ctx, src, remote, mark.ETag, mark.SeenAt)
}

// StoreLessonsMark remembers update as the checkout's mark, under a lock and by rename, so that
// two session starts at once keep each other's checkouts. The seen time never falls: a session
// that stored an older answer last may name a title again, never miss one.
func (c *Checkout) StoreLessonsMark(ctx context.Context, update LessonsUpdate) error {
	path, err := LessonsSeenPath()
	if err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return fmt.Errorf("create %s: %w", filepath.Dir(path), err)
	}
	unlock, err := lockFile(ctx, path+".lock")
	if err != nil {
		return err
	}
	defer unlock()
	seen, err := loadLessonsSeen(path)
	// rule-10-no-op -- reason: LessonsMark reported this file to the session start that asked; replacing it costs the other checkouts their mark, so their sessions get every title once more.
	if err != nil {
		seen = lessonsSeen{}
	}
	seenAt, err := newestInstant(seen.Checkouts[c.Root].SeenAt, update.SeenAt)
	if err != nil {
		return fmt.Errorf("%s: %w", path, err)
	}
	if seen.Checkouts == nil {
		seen.Checkouts = map[string]LessonsMark{}
	}
	seen.Checkouts[c.Root] = LessonsMark{ETag: update.ETag, SeenAt: seenAt}
	data, err := json.MarshalIndent(seen, "", "  ")
	if err != nil {
		return fmt.Errorf("encode the lessons seen: %w", err)
	}
	return writeFileAtomic(path, append(data, '\n'), 0o600)
}
