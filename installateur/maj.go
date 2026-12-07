package main

import (
	"bufio"
	"crypto/sha256"
	"encoding/json"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
)

// ------------------------------------------------------------------ installateur qui se met à jour tout seul

// seMettreAJour : si la branche mod-client-dist publie un installateur différent de celui-ci, il le télécharge, vérifie
// son empreinte, prend sa place et le relance avec les mêmes options. Rend (code de sortie, vrai) s'il a relancé.
// Au moindre souci, rien ne change : l'installateur actuel continue.
func seMettreAJour(src Sources, dire func(string, ...any)) (int, bool) {
	moi, err := os.Executable()
	if err != nil {
		return 0, false
	}
	if m, err := filepath.EvalSymlinks(moi); err == nil {
		moi = m
	}
	neuf, ok := nouvelInstallateur(src, moi)
	if !ok {
		return 0, false
	}
	if err := remplacerExecutable(moi, neuf); err != nil {
		dire("(Nouvel installateur trouvé mais pas posé : %v.)", err)
		return 0, false
	}
	dire("Nouvel installateur téléchargé : il reprend la suite.\n")
	cmd := exec.Command(moi, append(os.Args[1:], "-sans-maj")...)
	cmd.Stdin, cmd.Stdout, cmd.Stderr = os.Stdin, os.Stdout, os.Stderr
	if err := cmd.Run(); err != nil {
		if e, ok := err.(*exec.ExitError); ok {
			return e.ExitCode(), true
		}
		dire("(Le nouvel installateur n'a pas démarré : %v.)", err)
		return 1, true
	}
	return 0, true
}

// nouvelInstallateur rend le nouvel installateur publié s'il diffère de celui qui tourne (empreinte vérifiée).
func nouvelInstallateur(src Sources, moi string) ([]byte, bool) {
	d, err := telecharger(src.Depot + "/installateur/dernier.json")
	if err != nil {
		return nil, false
	}
	var m struct {
		Version string `json:"version"`
		Fichier string `json:"fichier"`
		Sha256  string `json:"sha256"`
	}
	if json.Unmarshal(d, &m) != nil || m.Sha256 == "" || m.Fichier == "" || strings.Contains(m.Fichier, "..") {
		return nil, false
	}
	actuel, err := os.ReadFile(moi)
	if err != nil || strings.EqualFold(empreinte(sha256.New(), actuel), m.Sha256) {
		return nil, false
	}
	neuf, err := telecharger(src.Depot + "/" + m.Fichier)
	if err != nil || !strings.EqualFold(empreinte(sha256.New(), neuf), m.Sha256) {
		return nil, false
	}
	return neuf, true
}

// remplacerExecutable : sous Windows, un .exe qui tourne ne peut pas être effacé, mais il peut être renommé.
func remplacerExecutable(chemin string, neuf []byte) error {
	ancien := chemin + ".ancien"
	_ = os.Remove(ancien)
	if err := os.Rename(chemin, ancien); err != nil {
		return err
	}
	if err := os.WriteFile(chemin, neuf, 0o755); err != nil {
		_ = os.Rename(ancien, chemin)
		return err
	}
	return nil
}

func nettoyerAncienneVersion() {
	if moi, err := os.Executable(); err == nil {
		_ = os.Remove(moi + ".ancien")
	}
}

// copieInstallateur pose une copie de l'installateur dans le dossier du jeu (c'est elle que le raccourci lance) et rend
// son chemin.
func copieInstallateur(jeu, nom string) (string, error) {
	moi, err := os.Executable()
	if err != nil {
		return "", err
	}
	cible := filepath.Join(jeu, nom+".exe")
	if a, err1 := filepath.Abs(moi); err1 == nil {
		if b, err2 := filepath.Abs(cible); err2 == nil && strings.EqualFold(a, b) {
			return cible, nil
		}
	}
	d, err := os.ReadFile(moi)
	if err != nil {
		return "", err
	}
	if existant, err := os.ReadFile(cible); err == nil && string(existant) == string(d) {
		return cible, nil
	}
	if err := ecrire(cible, d); err != nil {
		return "", err
	}
	return cible, nil
}

// ------------------------------------------------------------------ le launcher du joueur

// Lanceur : un launcher Minecraft trouvé sur l'ordinateur (un fichier à ouvrir, ou une appli du Microsoft Store).
type Lanceur struct {
	Chemin string // .exe ou raccourci .lnk
	Appli  string // identifiant d'appli du Store (famille!appli)
	Source string // où on l'a trouvé (pour le dire au joueur)
}

func (l Lanceur) Nom() string {
	if l.Appli != "" {
		return "Microsoft Store"
	}
	return l.Chemin
}

func (l Lanceur) valide(existe func(string) bool) bool {
	if l.Appli != "" {
		return !strings.ContainsAny(l.Appli, "\"\r\n") && strings.Contains(l.Appli, "!")
	}
	return l.Chemin != "" && existe(l.Chemin)
}

func fichierExiste(chemin string) bool {
	st, err := os.Stat(chemin)
	return err == nil && !st.IsDir()
}

func lireLauncherRetenu(jeu string) Lanceur {
	d, err := os.ReadFile(filepath.Join(jeu, "launcher.txt"))
	if err != nil {
		return Lanceur{}
	}
	ligne := strings.TrimSpace(strings.SplitN(string(d), "\n", 2)[0])
	if a, ok := strings.CutPrefix(ligne, "appli:"); ok {
		return Lanceur{Appli: a, Source: "retenu"}
	}
	return Lanceur{Chemin: ligne, Source: "retenu"}
}

func retenirLauncher(jeu string, l Lanceur) {
	if jeu == "" || (l.Chemin == "" && l.Appli == "") {
		return
	}
	ligne := l.Chemin
	if l.Appli != "" {
		ligne = "appli:" + l.Appli
	}
	_ = ecrire(filepath.Join(jeu, "launcher.txt"), []byte(ligne+"\n"))
}

// nettoyerChemin : un chemin collé ou glissé dans la console (guillemets, espaces, « chemin,0 » d'une icône).
func nettoyerChemin(s string) string {
	s = strings.TrimSpace(s)
	s = strings.Trim(s, `"'`)
	if i := strings.LastIndex(s, ","); i > 0 && strings.Trim(s[i+1:], "-0123456789 ") == "" {
		s = strings.Trim(strings.TrimSpace(s[:i]), `"`)
	}
	return s
}

// candidatsDossier : un dossier d'installation donné par Windows → les .exe possibles du launcher dedans.
func candidatsDossier(dossier string) []string {
	dossier = nettoyerChemin(dossier)
	if dossier == "" {
		return nil
	}
	if strings.HasSuffix(strings.ToLower(dossier), ".exe") {
		return []string{dossier}
	}
	return []string{
		filepath.Join(dossier, "MinecraftLauncher.exe"),
		filepath.Join(dossier, "Minecraft.exe"),
		filepath.Join(dossier, "Content", "Minecraft.exe"),
		filepath.Join(dossier, "Content", "MinecraftLauncher.exe"),
	}
}

// lireTrouvailles lit ce que la recherche PowerShell a écrit, une trouvaille par ligne : « P|chemin » (launcher en
// train de tourner), « A|famille!appli » (Store), « R|dossier ou exe » (registre), « L|raccourci.lnk ». Rend les
// launchers dans l'ordre de préférence, sans doublons et seulement ceux qui existent.
func lireTrouvailles(sortie string, existe func(string) bool) []Lanceur {
	var parType = map[string][]Lanceur{}
	sc := bufio.NewScanner(strings.NewReader(sortie))
	for sc.Scan() {
		ligne := strings.TrimSpace(strings.TrimPrefix(sc.Text(), "\ufeff"))
		t, v, ok := strings.Cut(ligne, "|")
		if !ok || strings.TrimSpace(v) == "" {
			continue
		}
		v = strings.TrimSpace(v)
		switch t {
		case "P":
			parType[t] = append(parType[t], Lanceur{Chemin: nettoyerChemin(v), Source: "ouvert"})
		case "A":
			parType[t] = append(parType[t], Lanceur{Appli: v, Source: "Microsoft Store"})
		case "R":
			for _, c := range candidatsDossier(v) {
				parType[t] = append(parType[t], Lanceur{Chemin: c, Source: "registre"})
			}
		case "L":
			parType[t] = append(parType[t], Lanceur{Chemin: nettoyerChemin(v), Source: "raccourci"})
		}
	}
	var res []Lanceur
	vus := map[string]bool{}
	for _, t := range []string{"P", "A", "R", "L"} {
		for _, l := range parType[t] {
			cle := strings.ToLower(strings.ReplaceAll(l.Chemin, "/", `\`) + "|" + l.Appli)
			if vus[cle] || !l.valide(existe) {
				continue
			}
			vus[cle] = true
			res = append(res, l)
		}
	}
	return res
}

// demanderLauncher : rien trouvé, on demande au joueur de glisser son launcher dans la fenêtre (une seule fois : il
// est retenu).
func demanderLauncher(entree *bufio.Reader, dire func(string, ...any)) (Lanceur, bool) {
	dire("\nJe ne trouve pas ton launcher Minecraft. Glisse ici son icône (ou son .exe), puis appuie sur Entrée.")
	dire("(Entrée seule pour passer : tu l'ouvriras toi-même.)")
	ligne, _ := entree.ReadString('\n')
	c := nettoyerChemin(ligne)
	if c == "" || !fichierExiste(c) {
		return Lanceur{}, false
	}
	return Lanceur{Chemin: c, Source: "choisi"}, true
}
