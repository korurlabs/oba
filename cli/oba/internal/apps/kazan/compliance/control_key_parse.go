package compliance

import (
	"errors"
	"fmt"
	"regexp"
	"strings"
	"unicode/utf8"
)

// keyPattern is the shape of a control key: the organization's prefix (a capital, then one to nine
// capitals or digits, as the API checks it), a dash and the number.
var keyPattern = regexp.MustCompile(`^[A-Z][A-Z0-9]{1,9}-[0-9]+$`)

// prefixPattern is the shape the API accepts for the prefix of new control keys.
var prefixPattern = regexp.MustCompile(`^[A-Z][A-Z0-9]{1,9}$`)

var errNoPrefix = errors.New("--prefix is required, such as KCTL")

// controlKey returns arg in upper case and true when it has the shape of a control key, such as
// kctl-07.
func controlKey(arg string) (string, bool) {
	key := strings.ToUpper(strings.TrimSpace(arg))
	return key, keyPattern.MatchString(key)
}

// ParseKey returns the key a --key flag names, in upper case, or "" for none. The API matches it
// exactly with case ignored; the shape is not checked, so a key of an old prefix is still found. A
// bare number is refused, since the prefix is part of the key.
func ParseKey(value string) (string, error) {
	key := strings.ToUpper(strings.TrimSpace(value))
	if key == "" {
		return "", nil
	}
	if isDigits(key) {
		return "", numberNotKey(value)
	}
	if n := utf8.RuneCountInString(key); n > maxKeyLength {
		return "", fmt.Errorf("--key must be at most %d characters, got %d", maxKeyLength, n)
	}
	return key, nil
}

// ParsePrefix checks a prefix for new control keys as the API does: 2 to 10 capitals and digits,
// starting with a capital. It is not upper-cased, so that the value checked is the value sent.
func ParsePrefix(value string) (string, error) {
	prefix := strings.TrimSpace(value)
	if prefix == "" {
		return "", errNoPrefix
	}
	if !prefixPattern.MatchString(prefix) {
		return "", fmt.Errorf("invalid prefix %q: it must be 2 to 10 upper-case letters and digits, "+
			"starting with a letter, such as KCTL", value)
	}
	return prefix, nil
}

// numberNotKey refuses a bare number where a key is expected.
func numberNotKey(arg string) error {
	return fmt.Errorf("%q is a number, not a key: pass the whole key, such as KCTL-%s",
		strings.TrimSpace(arg), keyNumber(strings.TrimSpace(arg)))
}

// keyNumber writes digits as the number part of a stored key: the API pads it to at least two
// digits, so 7 and 007 are both stored as 07.
func keyNumber(digits string) string {
	n := strings.TrimLeft(digits, "0")
	for utf8.RuneCountInString(n) < 2 {
		n = "0" + n
	}
	return n
}

// unpadded reports whether key has a number of one digit, which no stored key has.
func unpadded(key string) bool {
	i := strings.LastIndexByte(key, '-')
	return i >= 0 && len(key)-i-1 == 1
}

func isDigits(s string) bool {
	if s == "" {
		return false
	}
	for _, r := range s {
		if r < '0' || r > '9' {
			return false
		}
	}
	return true
}
