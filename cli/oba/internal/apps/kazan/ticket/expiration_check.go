package ticket

import (
	"encoding/json"
	"errors"
	"fmt"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
)

// typeExpiration is the ticket type that carries an expiration: a renewal planned ahead of an
// expiry. A failure that has already happened, such as a certificate that expired in production,
// is an INCIDENT.
const typeExpiration = "EXPIRATION"

// ExpirationTypes are what an EXPIRATION ticket says expires, in the API's declaration order.
var ExpirationTypes = []string{"CERTIFICATE", "DOMAIN", "CREDENTIAL", "SUBSCRIPTION", "LICENSE", "CONTRACT", "WARRANTY", "OTHER"}

// The limits of an expiration, equal to the API's: the first reminder goes out 1 to 365 days
// before the expiry, and a recurring expiry comes back 1 to 120 months after the last one.
const (
	minFirstReminderDays = 1
	maxFirstReminderDays = 365
	minRenewalMonths     = 1
	maxRenewalMonths     = 120
)

// errExpirationOnly refuses an expiration on another ticket type, which the API would refuse
// with KAZ_VAL_117.
var errExpirationOnly = errors.New(`"expiration" and --asset apply only to "type": "EXPIRATION"`)

// errExpirationRequired refuses an EXPIRATION ticket without its expiration, which the API would
// refuse with KAZ_VAL_116.
var errExpirationRequired = errors.New(`an EXPIRATION ticket needs "expiration" with its "type", "expiresAt" and "firstReminderDays"`)

// errExpirationKind refuses a type change into or out of EXPIRATION, which the API would refuse
// with KAZ_VAL_115: the reminders sent and the renewal series belong to the ticket's type.
var errExpirationKind = errors.New("an EXPIRATION ticket keeps its type, and no other ticket becomes one: " +
	"create a new ticket of that type instead")

// checkExpiration refuses, before any call, an expiration or --asset on a ticket of type typ
// other than EXPIRATION, and an EXPIRATION ticket whose expiration lacks a required value or holds
// one the API would refuse. expiresAt must be an RFC 3339 instant with Z or an offset, since a
// bare day has no zone to tell which moment it ends.
func checkExpiration(typ string, exp *client.TicketExpirationRequest, asset *string) error {
	if typ != typeExpiration {
		if exp != nil || asset != nil {
			return errExpirationOnly
		}
		return nil
	}
	if exp == nil {
		return errExpirationRequired
	}
	if exp.Type == "" {
		return fmt.Errorf(`"expiration.type" is required: %s`, orList(ExpirationTypes))
	}
	if err := keyValue("expiration.type", exp.Type, ExpirationTypes); err != nil {
		return err
	}
	if _, err := time.Parse(time.RFC3339, exp.ExpiresAt); err != nil {
		return fmt.Errorf(`"expiration.expiresAt" must be an RFC 3339 instant with Z or an offset, such as `+
			`2027-03-31T23:59:59+02:00, got %q`, exp.ExpiresAt)
	}
	if d := exp.FirstReminderDays; d == nil || *d < minFirstReminderDays || *d > maxFirstReminderDays {
		return fmt.Errorf(`"expiration.firstReminderDays" is required, %d to %d days before the expiry`,
			minFirstReminderDays, maxFirstReminderDays)
	}
	if m := exp.RenewalMonths; m != nil && (*m < minRenewalMonths || *m > maxRenewalMonths) {
		return fmt.Errorf(`"expiration.renewalMonths" must be %d to %d, or null for a one-off expiry, got %d`,
			minRenewalMonths, maxRenewalMonths, *m)
	}
	return nil
}

// checkUpdateExpiration checks the merged update body: its type stays EXPIRATION, or stays
// another type, as storedType was, and its expiration passes checkExpiration.
func checkUpdateExpiration(body map[string]json.RawMessage, storedType string) error {
	merged, err := DecodeChecked(body)
	if err != nil {
		return err
	}
	typ := storedType
	if merged.Type != nil {
		typ = *merged.Type
	}
	if (typ == typeExpiration) != (storedType == typeExpiration) {
		return errExpirationKind
	}
	return checkExpiration(typ, merged.Expiration, nil)
}

// utcExpiresAt puts expiration.expiresAt of obj in UTC with Z, the form every instant takes on
// the wire, so that the same expiry typed with an offset reads as no change on update. A value
// that is not an RFC 3339 instant stays as given, for checkExpiration to refuse: a bare day has no
// zone to tell which moment it ends, so it is never turned into one here.
func utcExpiresAt(obj map[string]json.RawMessage) {
	expiration, ok := nestedObject(obj, keyExpiration)
	if !ok {
		return
	}
	var expiresAt string
	if json.Unmarshal(expiration["expiresAt"], &expiresAt) != nil {
		return
	}
	if _, err := time.Parse(time.RFC3339, expiresAt); err != nil {
		return
	}
	utc, err := dates.ToAPIInstant(expiresAt)
	if err != nil {
		return // rule-10-no-op -- reason: the value parsed as RFC 3339 above, which ToAPIInstant always accepts
	}
	expiration["expiresAt"] = rawJSON(utc)
	obj[keyExpiration] = rawJSON(expiration)
}

// assetID resolves --asset to the id of exactly one asset of the organization, by its key, such
// as KAST-03, through the exact key filter, or by its id; none exits 2.
func assetID(r *Resolver, ref string) (string, error) {
	asset, err := compliance.ResolveAsset(r.Client(), ref)
	if err != nil {
		return "", fmt.Errorf("failed to resolve --asset: %w", err)
	}
	return asset.ID, nil
}
