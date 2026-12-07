//go:build windows

package main

import (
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
