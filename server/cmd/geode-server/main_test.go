package main

import (
	"strings"
	"testing"
)

// Somebody puts the token itself where its file belongs; the server stops with this error, and that stands in the log.
func TestSecretIsNotInTheError(t *testing.T) {
	const token = "test-test-test-test-test-test-xx"
	t.Setenv("GEODE_TOKEN_FILE", token)
	if _, err := secret("GEODE_TOKEN_FILE"); err == nil || strings.Contains(err.Error(), token) {
		t.Fatal(err)
	}
}
