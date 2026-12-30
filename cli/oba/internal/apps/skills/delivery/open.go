package delivery

import (
	"context"
	"errors"
	"fmt"
	"os"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

const (
	// OnlineTimeout bounds the API calls of a launch or a session start: past it the session
	// starts on the cached release.
	OnlineTimeout = 3 * time.Second
	// ColdTimeout replaces OnlineTimeout at the session start of a checkout with no release yet, as
	// on a fresh machine: it fetches the whole release, some 300 files, and the session can do
	// nothing without it.
	ColdTimeout = 60 * time.Second
	// lockTimeout bounds the wait for another oba skills command of the same checkout.
	lockTimeout = 10 * time.Second
)

// Variables the launcher hands to Claude Code and its hooks.
const (
	EnvRelease      = "SKILLS_RELEASE"
	EnvReleaseState = "SKILLS_RELEASE_STATE"
	EnvLaunched     = "SKILLS_LAUNCHED"
	EnvCheckout     = "SKILLS_CHECKOUT"
	// EnvOffline carries the reason the launcher did not reach Skills to the session start hook.
	EnvOffline = "SKILLS_OFFLINE"
)

// Machine is how a command reaches Skills: the API with the machine token, found once per command
// since each read may start kagi. API is nil without a token, and Err then says why. In a cloud
// run API sends no token, and the egress proxy adds the environment's network secret.
type Machine struct {
	API *client.Client
	Err error
}

// ConnectMachine finds the machine token within OnlineTimeout. Only an API that is reached over
// neither https nor loopback, or a cloud marker that cannot be used, is an error: without a token,
// a command works from its caches and says why.
func ConnectMachine(ctx context.Context) (Machine, error) {
	apiURL := machine.APIURL()
	if err := machine.CheckTransport(apiURL); err != nil {
		return Machine{}, err
	}
	tokenCtx, cancel := context.WithTimeout(ctx, OnlineTimeout)
	defer cancel()
	token, err := machine.Token(tokenCtx)
	if err != nil {
		return Machine{Err: err}, nil
	}
	api, err := machine.NewClient(apiURL, token)
	if err != nil {
		return Machine{}, err
	}
	return Machine{API: api}, nil
}

// RefreshRepositoryList refreshes the cached repository list with the machine token; without a
// token the cache stays and the error says why.
func (m Machine) RefreshRepositoryList(ctx context.Context) (RepositoryList, error) {
	if m.API == nil {
		cached, loadErr := LoadRepositoryList()
		reason := m.Err
		if reason == nil {
			reason = errors.New("no machine token")
		}
		return cached, errors.Join(refreshFailed(reason), loadErr)
	}
	return RefreshRepositoryList(ctx, m.API)
}

// Open prepares delivery for a checkout. Online, it also finds the machine token; without one
// the deliverer works from the cache and says why.
func Open(ctx context.Context, checkout *Checkout, online bool) (*Deliverer, error) {
	if !online {
		return OpenWith(checkout, Machine{})
	}
	m, err := ConnectMachine(ctx)
	if err != nil {
		return nil, err
	}
	return OpenWith(checkout, m)
}

// OpenWith prepares delivery for a checkout with a machine found before; an empty Machine works
// offline.
func OpenWith(checkout *Checkout, m Machine) (*Deliverer, error) {
	keys, err := TrustedKeys(machine.APIURL())
	if err != nil {
		return nil, err
	}
	cache, err := DefaultCache()
	if err != nil {
		return nil, err
	}
	d := &Deliverer{Checkout: checkout, Keys: keys, Cache: cache, OnlineTimeout: OnlineTimeout, SourceError: m.Err}
	// A nil *client.Client must not become a non-nil Source.
	if m.API != nil {
		d.Source = m.API
	}
	return d, nil
}

// LockContext bounds a command's wait for the checkout lock.
func LockContext(ctx context.Context) (context.Context, context.CancelFunc) {
	return context.WithTimeout(ctx, lockTimeout)
}

// SessionStartContext bounds the sync of a session start. A checkout with no release to start on
// gets ColdTimeout for its API calls, after the wait for the lock, which LockContext alone would
// cut short; a checkout with a release keeps OnlineTimeout and LockContext.
func (d *Deliverer) SessionStartContext(ctx context.Context) (context.Context, context.CancelFunc) {
	// A release that cannot be read counts as none; the sync reports why.
	if active, _, _ := d.ActiveRelease(); active != nil {
		return LockContext(ctx)
	}
	d.OnlineTimeout = ColdTimeout
	return context.WithTimeout(ctx, lockTimeout+ColdTimeout)
}

// CurrentCheckout is the checkout of the working directory.
func CurrentCheckout() (*Checkout, error) {
	dir, err := os.Getwd()
	if err != nil {
		return nil, fmt.Errorf("read the working directory: %w", err)
	}
	return FindCheckout(dir)
}

// NotDelivered is the answer of a delivery command in a checkout Skills does not manage.
func NotDelivered(checkout *Checkout) error {
	switch checkout.Kind {
	case NotRepository:
		return fmt.Errorf("%s is in no git checkout", checkout.Root)
	case NotSkills:
		err := fmt.Errorf("no remote of %s is on the organization's repository list; its agent config is not delivered by Skills", checkout.Root)
		for _, warning := range UnresolvedWarnings(checkout) {
			err = fmt.Errorf("%w; %s", err, warning)
		}
		return err
	case NotCutOver:
		return fmt.Errorf("%s still syncs from korurlabs/agents (.agents/.managed.json); Skills delivers to it after the cutover", checkout.Root)
	}
	return errors.New("the checkout is delivered by Skills")
}

// FeedbackSourceOf is the plan feedback source of d, nil when d has none.
func FeedbackSourceOf(d *Deliverer) FeedbackSource {
	if d == nil {
		return nil
	}
	src, _ := d.Source.(FeedbackSource)
	return src
}
