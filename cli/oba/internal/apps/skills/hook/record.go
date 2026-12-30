package hook

import (
	"context"
	"fmt"
	"io"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/sender"
)

// flushBounds are how long the record hook of a cloud run waits, after it queued the event, for
// the session's queue to reach Skills. The VM may be reclaimed once the session stops, and with it
// what the detached sender had not sent yet. Stop ends every turn and leaves time; the SessionEnd
// hooks share a short budget, so Stop is where the queue goes out.
var flushBounds = map[string]time.Duration{"Stop": 20 * time.Second, "SessionEnd": time.Second}

// flushQueue sends a session's queue before the hook returns; tests replace it.
var flushQueue = sender.Flush

// recordHook is `oba skills hook record`: it queues the event for Skills and makes sure a sender runs.
// Only a session in a checkout Skills recognises is recorded; in any other checkout the hook
// writes nothing, so nothing of it, its remotes included, reaches Skills. It prints nothing on
// stdout, and every error is one stderr line with exit 0, so recording never blocks or fails
// Claude Code. In a cloud run it also sends the session's queue itself after Stop and SessionEnd.
func recordHook(ctx context.Context, raw []byte, stderr io.Writer) error {
	in, err := capture.Decode(raw)
	if err != nil {
		return hookFailed(stderr, fmt.Errorf("nothing recorded: %w", err))
	}
	checkout, err := recordedCheckout(ctx, in)
	if err != nil {
		return hookFailed(stderr, fmt.Errorf("nothing recorded: %w", err))
	}
	if checkout == nil {
		return nil
	}
	// The session is reported with the remote that put the checkout on the list, not origin's,
	// which in a fork is the developer's own repository that Skills does not serve.
	remote, _, err := checkout.Remotes()
	if err != nil {
		return hookFailed(stderr, fmt.Errorf("nothing recorded: %w", err))
	}
	queued, err := capture.Record(in, remote, time.Now(), stderr)
	if err != nil {
		return hookFailed(stderr, fmt.Errorf("nothing recorded: %w", err))
	}
	if !queued {
		return nil
	}
	_ = hookFailed(stderr, flushCloud(ctx, in))
	return hookFailed(stderr, startSender())
}

// flushCloud sends the session's queue to Skills before the hook returns, in a cloud run after it
// queued a Stop or SessionEnd event, for at most the event's bound. A queue that does not reach
// Skills in that time stays queued for the sender; the error says so, and the session still stops.
func flushCloud(ctx context.Context, in map[string]any) error {
	name, _ := in["hook_event_name"].(string)
	bound, flushes := flushBounds[name]
	if !flushes || !machine.Cloud() {
		return nil
	}
	ctx, cancel := context.WithTimeout(ctx, bound)
	defer cancel()
	if err := flushQueue(ctx, capture.SessionIDOf(in)); err != nil {
		return fmt.Errorf("queued, but not sent to Skills within %s: %w", bound, err)
	}
	return nil
}

// recordedCheckout is the checkout of the event's directory when one of its remotes is on the
// cached repository list, nil when none is. The list is only read here; only a cloud run without
// a cached list fetches it first (see findCheckout). A directory outside git is an error that
// names the directory, since there the list is not the reason nothing is recorded.
func recordedCheckout(ctx context.Context, in map[string]any) (*delivery.Checkout, error) {
	dir, err := capture.EventDir(in)
	if err != nil {
		return nil, err
	}
	checkout, err := findCheckout(ctx, dir, delivery.OnlineTimeout)
	if err != nil {
		return nil, err
	}
	switch checkout.Kind {
	case delivery.NotRepository:
		return nil, fmt.Errorf("%s is not inside a git repository", dir)
	case delivery.NotSkills:
		return nil, nil
	}
	return checkout, nil
}

// startSender starts the process that sends the queue to Skills, unless one runs or was started
// too recently. The queue is durable, so a sender that does not start loses nothing.
func startSender() error {
	_, err := sender.StartDetached()
	if err != nil {
		return fmt.Errorf("queued, but the sender did not start: %w", err)
	}
	return nil
}
