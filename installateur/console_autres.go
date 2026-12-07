//go:build !windows

package main

import "errors"

func preparerConsole() {}

func launcherOuvert() bool { return false }

func launcherEnCours() (Lanceur, bool) { return Lanceur{}, false }

func trouverLauncher(jeu string) (Lanceur, bool) {
	if l := lireLauncherRetenu(jeu); l.valide(fichierExiste) {
		return l, true
	}
	return Lanceur{}, false
}

func ouvrirLauncher(l Lanceur) error {
	return errors.New("ouvre le launcher Minecraft à la main")
}

func poserRaccourci(jeu, nom string, l Lanceur) (string, error) { return "", nil }
