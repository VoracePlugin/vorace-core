//go:build windows

package main

import "unsafe"

func uintptrDe(p *uint16) uintptr { return uintptr(unsafe.Pointer(p)) }
