package guardrail

import (
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
)

// Write checks the guardrail and writes it below dir at its repository path, creating the
// directories it needs. It refuses an existing file, so a guardrail is never overwritten; it
// returns the path it wrote.
func Write(dir string, g Guardrail) (string, error) {
	if err := Check(g); err != nil {
		return "", err
	}
	content, err := Render(g)
	if err != nil {
		return "", err
	}
	path := filepath.Join(dir, filepath.FromSlash(g.Path()))
	if err := os.MkdirAll(filepath.Dir(path), 0o750); err != nil {
		return "", fmt.Errorf("create the guardrails directory: %w", err)
	}
	// O_EXCL makes the existence check and the creation one step, so a file written in between is
	// never overwritten either.
	file, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0o644) // #nosec G302,G304 -- a config file below the directory the user names
	if errors.Is(err, fs.ErrExist) {
		return "", fmt.Errorf("%s already exists; edit it, or choose another name", path)
	}
	if err != nil {
		return "", fmt.Errorf("create %s: %w", path, err)
	}
	if _, err := file.Write(content); err != nil {
		return "", errors.Join(fmt.Errorf("write %s: %w", path, err), file.Close(), removeHalfWritten(path))
	}
	if err := file.Close(); err != nil {
		return "", errors.Join(fmt.Errorf("write %s: %w", path, err), removeHalfWritten(path))
	}
	return path, nil
}

// removeHalfWritten removes a file whose write failed, so a later run does not refuse it as existing.
func removeHalfWritten(path string) error {
	if err := os.Remove(path); err != nil {
		return fmt.Errorf("remove the half-written %s: %w", path, err)
	}
	return nil
}
