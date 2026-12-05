//go:build windows

package main

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
)

// La console de Windows en UTF-8, pour que les accents s'affichent.
func preparerConsole() {
	k := syscall.NewLazyDLL("kernel32.dll")
	_, _, _ = k.NewProc("SetConsoleOutputCP").Call(65001)
	_, _, _ = k.NewProc("SetConsoleCP").Call(65001)
	_, _, _ = k.NewProc("SetConsoleTitleW").Call(uintptrTitre("Installateur"))
}

func uintptrTitre(s string) uintptr {
	p, err := syscall.UTF16PtrFromString(s)
	if err != nil {
		return 0
	}
	return uintptrDe(p)
}

// launcherOuvert : le launcher Minecraft tourne-t-il ? (il réécrit ses profils en se fermant)
func launcherOuvert() bool {
	for _, nom := range []string{"Minecraft.exe", "MinecraftLauncher.exe"} {
		out, err := exec.Command("tasklist", "/FI", "IMAGENAME eq "+nom, "/NH").Output()
		if err == nil && strings.Contains(strings.ToLower(string(out)), strings.ToLower(nom)) {
			return true
		}
	}
	return false
}

// ouvrirLauncher lance le launcher Minecraft officiel (version classique, sinon celle du Microsoft Store).
func ouvrirLauncher() error {
	for _, base := range []string{os.Getenv("ProgramFiles(x86)"), os.Getenv("ProgramFiles")} {
		if base == "" {
			continue
		}
		exe := filepath.Join(base, "Minecraft Launcher", "MinecraftLauncher.exe")
		if _, err := os.Stat(exe); err == nil {
			return exec.Command(exe).Start()
		}
	}
	return exec.Command("cmd", "/c", "start", "", `shell:AppsFolder\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft`).Start()
}
