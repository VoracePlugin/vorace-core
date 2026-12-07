//go:build windows

package main

import (
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
)

// Recherche du launcher Minecraft (Java) installé, quelle que soit sa version : launcher classique (installé n'importe
// où, même sur un autre disque), appli Xbox (dossier XboxGames), Microsoft Store, ou à défaut un raccourci du menu
// Démarrer ou du bureau. Une ligne par trouvaille, lue par lireTrouvailles.
const rechercheLauncher = `
$ErrorActionPreference = 'SilentlyContinue'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
Get-Process -Name MinecraftLauncher, Minecraft | ForEach-Object { if ($_.Path) { 'P|' + $_.Path } }
if ($env:VORACE_SANS_STORE -ne '1') {
  Get-AppxPackage | Where-Object { $_.Name -like '*4297127D64EC6*' -or $_.Name -like '*MinecraftLauncher*' -or $_.Name -like '*MinecraftJava*' } | ForEach-Object {
    $p = $_
    $m = Get-AppxPackageManifest $p
    foreach ($a in $m.Package.Applications.Application) { 'A|' + $p.PackageFamilyName + '!' + $a.Id }
  }
}
$cles = 'HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*', 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*', 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*'
Get-ItemProperty $cles | Where-Object { $_.DisplayName -like 'Minecraft Launcher*' } | ForEach-Object {
  if ($_.InstallLocation) { 'R|' + $_.InstallLocation }
  if ($_.DisplayIcon) { 'R|' + $_.DisplayIcon }
}
Get-ItemProperty 'HKLM:\SOFTWARE\WOW6432Node\Mojang\InstalledProducts\Minecraft Launcher', 'HKLM:\SOFTWARE\Mojang\InstalledProducts\Minecraft Launcher', 'HKCU:\SOFTWARE\Mojang\InstalledProducts\Minecraft Launcher' | ForEach-Object { if ($_.InstallLocation) { 'R|' + $_.InstallLocation } }
foreach ($base in ${env:ProgramFiles(x86)}, $env:ProgramFiles, (Join-Path $env:LOCALAPPDATA 'Programs')) { if ($base) { 'R|' + (Join-Path $base 'Minecraft Launcher') } }
Get-PSDrive -PSProvider FileSystem | ForEach-Object {
  'R|' + (Join-Path $_.Root 'XboxGames\Minecraft Launcher')
  'R|' + (Join-Path $_.Root 'Program Files (x86)\Minecraft Launcher')
  'R|' + (Join-Path $_.Root 'Program Files\Minecraft Launcher')
  'R|' + (Join-Path $_.Root 'Minecraft Launcher')
  'R|' + (Join-Path $_.Root 'Games\Minecraft Launcher')
  'R|' + (Join-Path $_.Root 'Jeux\Minecraft Launcher')
}
$dossiers = [Environment]::GetFolderPath('Programs'), [Environment]::GetFolderPath('CommonPrograms'), [Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('CommonDesktopDirectory')
$liens = $dossiers | Where-Object { $_ } | ForEach-Object { Get-ChildItem -Path $_ -Filter '*.lnk' -Recurse -Depth 2 }
$liens | Where-Object { $_.BaseName -like 'Minecraft Launcher*' } | ForEach-Object { 'L|' + $_.FullName }
$liens | Where-Object { $_.BaseName -eq 'Minecraft' } | ForEach-Object { 'L|' + $_.FullName }
`

func powershell(script string, env ...string) (string, error) {
	cmd := exec.Command("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script)
	cmd.Env = append(os.Environ(), env...)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	out, err := cmd.Output()
	return string(out), err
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

// launcherEnCours : le chemin du launcher ouvert en ce moment (c'est forcément celui du joueur).
func launcherEnCours() (Lanceur, bool) {
	out, _ := powershell(`$ErrorActionPreference = 'SilentlyContinue'; [Console]::OutputEncoding = [Text.Encoding]::UTF8; Get-Process -Name MinecraftLauncher, Minecraft | ForEach-Object { if ($_.Path) { 'P|' + $_.Path } }`)
	if l := lireTrouvailles(out, fichierExiste); len(l) > 0 {
		return l[0], true
	}
	return Lanceur{}, false
}

// trouverLauncher : celui retenu la dernière fois s'il est toujours là, sinon on cherche partout.
func trouverLauncher(jeu string) (Lanceur, bool) {
	if l := lireLauncherRetenu(jeu); l.valide(fichierExiste) {
		return l, true
	}
	out, _ := powershell(rechercheLauncher)
	if l := lireTrouvailles(out, fichierExiste); len(l) > 0 {
		return l[0], true
	}
	return Lanceur{}, false
}

// ouvrirLauncher : par l'explorateur, qui sait ouvrir un .exe, un raccourci .lnk ou une appli du Store.
func ouvrirLauncher(l Lanceur) error {
	switch {
	case l.Appli != "":
		return exec.Command("explorer.exe", `shell:AppsFolder\`+l.Appli).Start()
	case strings.EqualFold(filepath.Ext(l.Chemin), ".exe"):
		cmd := exec.Command(l.Chemin)
		cmd.Dir = filepath.Dir(l.Chemin)
		if err := cmd.Start(); err == nil {
			return nil
		}
		return exec.Command("explorer.exe", l.Chemin).Start()
	case l.Chemin != "":
		return exec.Command("explorer.exe", l.Chemin).Start()
	}
	return errors.New("aucun launcher")
}

// poserRaccourci : une copie de l'installateur dans le dossier du jeu et un raccourci « Babel » sur le bureau et dans le
// menu Démarrer. Le raccourci met tout à jour (installateur compris) puis ouvre le launcher, sans rien demander.
func poserRaccourci(jeu, nom string, l Lanceur) (string, error) {
	cible, err := copieInstallateur(jeu, nom)
	if err != nil {
		return "", err
	}
	icone := cible
	if l.Chemin != "" && strings.EqualFold(filepath.Ext(l.Chemin), ".exe") {
		icone = l.Chemin // l'icône du launcher Minecraft
	}
	out, err := powershell(`
$ErrorActionPreference = 'Stop'
$sh = New-Object -ComObject WScript.Shell
foreach ($d in [Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs')) {
  if (-not $d) { continue }
  $s = $sh.CreateShortcut((Join-Path $d ($env:V_NOM + '.lnk')))
  $s.TargetPath = $env:V_CIBLE
  $s.Arguments = '-rapide'
  $s.WorkingDirectory = $env:V_DOSSIER
  $s.IconLocation = $env:V_ICONE + ',0'
  $s.Description = 'Met ' + $env:V_NOM + ' à jour puis ouvre le launcher Minecraft'
  $s.Save()
}
'ok'`, "V_NOM="+nom, "V_CIBLE="+cible, "V_DOSSIER="+jeu, "V_ICONE="+icone)
	if err != nil || !strings.Contains(out, "ok") {
		if err == nil {
			err = errors.New(strings.TrimSpace(out))
		}
		return "", err
	}
	return cible, nil
}
