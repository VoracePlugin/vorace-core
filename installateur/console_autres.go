//go:build !windows

package main

import "errors"

func preparerConsole() {}

func launcherOuvert() bool { return false }

func ouvrirLauncher() error {
	return errors.New("ouvre le launcher Minecraft à la main")
}
