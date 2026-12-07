// Installateur du mod client de Vorace pour un serveur (Babel) : un clic, et le jeu est prêt.
//
// Il ne remplace pas le launcher Minecraft et ne demande aucun compte : il prépare un profil « Babel » dans le launcher
// officiel (Fabric, le mod Vorace Client, Fabric API, le serveur dans la liste), puis ouvre le launcher. Le relancer met
// tout à jour. Rien n'est touché dans le dossier .minecraft du joueur à part la liste des profils du launcher et la
// version Fabric ; le jeu de Babel a son propre dossier (.babel).
package main

import (
	"bufio"
	"bytes"
	"crypto/sha256"
	"crypto/sha512"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"hash"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"time"
)

//go:embed reglages.json
var reglagesInclus []byte

// version de l'installateur (donnée à la compilation : -ldflags "-X main.version=...")
var version = "dev"

type Reglages struct {
	Nom       string `json:"nom"`
	Dossier   string `json:"dossier"`
	Minecraft string `json:"minecraft"`
	Memoire   string `json:"memoire"`
	Serveur   struct {
		Nom     string `json:"nom"`
		Adresse string `json:"adresse"`
	} `json:"serveur"`
	// projets Modrinth installés en plus du mod Vorace Client (« fabric-api » au moins)
	Mods []string `json:"mods"`
}

// Sources : d'où viennent les fichiers (changées par les essais).
type Sources struct {
	Depot    string // branche mod-client-dist du dépôt : le mod et les réglages
	Fabric   string
	Modrinth string
}

func sourcesParDefaut() Sources {
	s := Sources{
		Depot:    "https://raw.githubusercontent.com/VoracePlugin/vorace-core/mod-client-dist",
		Fabric:   "https://meta.fabricmc.net",
		Modrinth: "https://api.modrinth.com",
	}
	if v := os.Getenv("VORACE_DEPOT"); v != "" {
		s.Depot = v
	}
	if v := os.Getenv("VORACE_FABRIC"); v != "" {
		s.Fabric = v
	}
	if v := os.Getenv("VORACE_MODRINTH"); v != "" {
		s.Modrinth = v
	}
	return s
}

type Options struct {
	Minecraft string // dossier .minecraft
	Jeu       string // dossier du jeu de Babel
	Lancer    bool
	Pause     bool
	Rapide    bool // lancé par le raccourci : pas d'attente à la fin si tout va bien
	Nom       string
}

var client = &http.Client{Timeout: 120 * time.Second}

func telecharger(adresse string) ([]byte, error) {
	req, err := http.NewRequest("GET", adresse, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", "VoracePlugin/vorace-core installateur/"+version)
	rep, err := client.Do(req)
	if err != nil {
		return nil, fmt.Errorf("impossible de joindre %s (vérifie ta connexion) : %w", hote(adresse), err)
	}
	defer rep.Body.Close()
	if rep.StatusCode != 200 {
		return nil, fmt.Errorf("%s a répondu %d pour %s", hote(adresse), rep.StatusCode, adresse)
	}
	return io.ReadAll(io.LimitReader(rep.Body, 256<<20))
}

func hote(adresse string) string {
	if u, err := url.Parse(adresse); err == nil && u.Host != "" {
		return u.Host
	}
	return adresse
}

func empreinte(h hash.Hash, donnees []byte) string {
	h.Write(donnees)
	return hex.EncodeToString(h.Sum(nil))
}

func ecrire(chemin string, donnees []byte) error {
	if err := os.MkdirAll(filepath.Dir(chemin), 0o755); err != nil {
		return err
	}
	tmp := chemin + ".tmp"
	if err := os.WriteFile(tmp, donnees, 0o644); err != nil {
		return err
	}
	_ = os.Remove(chemin)
	return os.Rename(tmp, chemin)
}

func dossierMinecraft() string {
	switch runtime.GOOS {
	case "windows":
		return filepath.Join(os.Getenv("APPDATA"), ".minecraft")
	case "darwin":
		h, _ := os.UserHomeDir()
		return filepath.Join(h, "Library", "Application Support", "minecraft")
	default:
		h, _ := os.UserHomeDir()
		return filepath.Join(h, ".minecraft")
	}
}

func dossierJeu(nom string) string {
	if runtime.GOOS == "windows" {
		return filepath.Join(os.Getenv("APPDATA"), nom)
	}
	h, _ := os.UserHomeDir()
	return filepath.Join(h, nom)
}

// ------------------------------------------------------------------ étapes

// fabric installe la version « Fabric » dans le launcher (comme l'installateur de Fabric) et rend son nom.
func fabric(src Sources, mc, minecraft string) (string, error) {
	liste, err := telecharger(src.Fabric + "/v2/versions/loader/" + url.PathEscape(mc))
	if err != nil {
		return "", err
	}
	var chargeurs []struct {
		Loader struct {
			Version string `json:"version"`
			Stable  bool   `json:"stable"`
		} `json:"loader"`
	}
	if err := json.Unmarshal(liste, &chargeurs); err != nil || len(chargeurs) == 0 {
		return "", fmt.Errorf("Fabric n'existe pas pour Minecraft %s", mc)
	}
	choisi := chargeurs[0].Loader.Version
	for _, c := range chargeurs {
		if c.Loader.Stable {
			choisi = c.Loader.Version
			break
		}
	}
	profil, err := telecharger(src.Fabric + "/v2/versions/loader/" + url.PathEscape(mc) + "/" + url.PathEscape(choisi) + "/profile/json")
	if err != nil {
		return "", err
	}
	var p struct {
		ID string `json:"id"`
	}
	if err := json.Unmarshal(profil, &p); err != nil || p.ID == "" || strings.ContainsAny(p.ID, `/\:`) {
		return "", errors.New("profil Fabric illisible")
	}
	dossier := filepath.Join(minecraft, "versions", p.ID)
	if err := ecrire(filepath.Join(dossier, p.ID+".json"), profil); err != nil {
		return "", err
	}
	// un jar vide du même nom, attendu par d'anciens launchers (l'installateur de Fabric fait pareil)
	jar := filepath.Join(dossier, p.ID+".jar")
	if _, err := os.Stat(jar); err != nil {
		if err := os.WriteFile(jar, nil, 0o644); err != nil {
			return "", err
		}
	}
	return p.ID, nil
}

type fichierMod struct {
	Cle, Nom, Adresse, Empreinte string
	Sha512                       bool
}

// modVorace : le dernier mod Vorace Client compilé (branche mod-client-dist).
func modVorace(src Sources) (fichierMod, error) {
	d, err := telecharger(src.Depot + "/mod/dernier.json")
	if err != nil {
		return fichierMod{}, err
	}
	var m struct {
		Version string `json:"version"`
		Fichier string `json:"fichier"`
		Sha256  string `json:"sha256"`
	}
	if err := json.Unmarshal(d, &m); err != nil || m.Fichier == "" || strings.Contains(m.Fichier, "..") {
		return fichierMod{}, errors.New("liste du mod illisible")
	}
	return fichierMod{Cle: "vorace-client", Nom: filepath.Base(m.Fichier), Adresse: src.Depot + "/" + m.Fichier, Empreinte: m.Sha256}, nil
}

// modModrinth : la dernière version d'un mod de Modrinth pour cette version du jeu, avec Fabric.
func modModrinth(src Sources, projet, mc string) (fichierMod, error) {
	q := url.Values{}
	q.Set("game_versions", `["`+mc+`"]`)
	q.Set("loaders", `["fabric"]`)
	d, err := telecharger(src.Modrinth + "/v2/project/" + url.PathEscape(projet) + "/version?" + q.Encode())
	if err != nil {
		return fichierMod{}, err
	}
	var versions []struct {
		Type  string `json:"version_type"`
		Files []struct {
			URL      string `json:"url"`
			Filename string `json:"filename"`
			Primary  bool   `json:"primary"`
			Hashes   struct {
				Sha512 string `json:"sha512"`
			} `json:"hashes"`
		} `json:"files"`
	}
	if err := json.Unmarshal(d, &versions); err != nil || len(versions) == 0 {
		return fichierMod{}, fmt.Errorf("le mod %s n'existe pas pour Minecraft %s", projet, mc)
	}
	v := versions[0]
	for _, c := range versions {
		if c.Type == "release" {
			v = c
			break
		}
	}
	if len(v.Files) == 0 {
		return fichierMod{}, fmt.Errorf("le mod %s n'a pas de fichier", projet)
	}
	f := v.Files[0]
	for _, c := range v.Files {
		if c.Primary {
			f = c
		}
	}
	if !strings.HasSuffix(f.Filename, ".jar") || strings.ContainsAny(f.Filename, `/\`) {
		return fichierMod{}, fmt.Errorf("fichier inattendu pour %s", projet)
	}
	return fichierMod{Cle: projet, Nom: f.Filename, Adresse: f.URL, Empreinte: f.Hashes.Sha512, Sha512: true}, nil
}

// installerMod pose le mod dans mods/ (rien à faire s'il y est déjà, intact) et retire son ancienne version.
func installerMod(m fichierMod, jeu string, etat map[string]string) (bool, error) {
	cible := filepath.Join(jeu, "mods", m.Nom)
	verifier := func(d []byte) bool {
		if m.Empreinte == "" {
			return true
		}
		if m.Sha512 {
			return strings.EqualFold(empreinte(sha512.New(), d), m.Empreinte)
		}
		return strings.EqualFold(empreinte(sha256.New(), d), m.Empreinte)
	}
	nouveau := true
	if d, err := os.ReadFile(cible); err == nil && verifier(d) {
		nouveau = false
	} else {
		d, err := telecharger(m.Adresse)
		if err != nil {
			return false, err
		}
		if !verifier(d) {
			return false, fmt.Errorf("%s : le fichier reçu n'est pas le bon (empreinte différente), rien n'a été installé", m.Nom)
		}
		if err := ecrire(cible, d); err != nil {
			return false, err
		}
	}
	if ancien := etat[m.Cle]; ancien != "" && ancien != m.Nom && !strings.ContainsAny(ancien, `/\`) {
		_ = os.Remove(filepath.Join(jeu, "mods", ancien))
	}
	etat[m.Cle] = m.Nom
	return nouveau, nil
}

// profil ajoute (ou met à jour) le profil du launcher officiel.
func profil(r Reglages, o Options, versionFabric string) error {
	chemin := filepath.Join(o.Minecraft, "launcher_profiles.json")
	racine := map[string]any{}
	if d, err := os.ReadFile(chemin); err == nil {
		dec := json.NewDecoder(bytes.NewReader(d))
		dec.UseNumber()
		if err := dec.Decode(&racine); err != nil {
			return fmt.Errorf("launcher_profiles.json illisible (%v) : ouvre le launcher une fois puis relance", err)
		}
		if _, err := os.Stat(chemin + ".avant-" + strings.ToLower(r.Nom)); err != nil {
			_ = os.WriteFile(chemin+".avant-"+strings.ToLower(r.Nom), d, 0o644)
		}
	}
	profils, _ := racine["profiles"].(map[string]any)
	if profils == nil {
		profils = map[string]any{}
	}
	cle := "vorace-" + strings.ToLower(r.Nom)
	maintenant := time.Now().UTC().Format("2006-01-02T15:04:05.000Z")
	p, _ := profils[cle].(map[string]any)
	if p == nil {
		p = map[string]any{"created": maintenant, "icon": "Enchanting_Table"}
	}
	p["name"] = r.Nom
	p["type"] = "custom"
	p["lastUsed"] = maintenant // le plus récent : c'est celui que le launcher propose
	p["lastVersionId"] = versionFabric
	p["gameDir"] = o.Jeu
	mem := r.Memoire
	if mem == "" {
		mem = "4G"
	}
	p["javaArgs"] = "-Xmx" + mem + " -XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M"
	profils[cle] = p
	racine["profiles"] = profils
	d, err := json.MarshalIndent(racine, "", "  ")
	if err != nil {
		return err
	}
	return ecrire(chemin, d)
}

// ------------------------------------------------------------------ déroulé

func installer(r Reglages, src Sources, o *Options, dire func(string, ...any)) error {
	if _, err := os.Stat(o.Minecraft); err != nil {
		return fmt.Errorf("Minecraft n'est pas installé ici : %s\nInstalle le launcher Minecraft, ouvre-le une fois, puis relance", o.Minecraft)
	}
	// réglages à jour (adresse du serveur, mods) ; ceux de l'installateur servent si le dépôt ne répond pas
	if d, err := telecharger(src.Depot + "/installateur.json"); err == nil {
		var distant Reglages
		if json.Unmarshal(d, &distant) == nil && distant.Minecraft != "" {
			if distant.Nom == "" {
				distant.Nom = r.Nom
			}
			if distant.Dossier == "" {
				distant.Dossier = r.Dossier
			}
			r = distant
		}
	}
	if o.Jeu == "" {
		o.Jeu = dossierJeu(r.Dossier)
	}
	dire("Minecraft %s, dossier du jeu : %s", r.Minecraft, o.Jeu)

	dire("1/4  Fabric...")
	vf, err := fabric(src, r.Minecraft, o.Minecraft)
	if err != nil {
		return err
	}
	dire("     %s", vf)

	dire("2/4  Mods...")
	etat := map[string]string{}
	cheminEtat := filepath.Join(o.Jeu, "installateur-etat.json")
	if d, err := os.ReadFile(cheminEtat); err == nil {
		_ = json.Unmarshal(d, &etat)
	}
	mods := []fichierMod{}
	mv, err := modVorace(src)
	if err != nil {
		return err
	}
	mods = append(mods, mv)
	for _, projet := range r.Mods {
		mm, err := modModrinth(src, projet, r.Minecraft)
		if err != nil {
			return err
		}
		mods = append(mods, mm)
	}
	for _, m := range mods {
		nouveau, err := installerMod(m, o.Jeu, etat)
		if err != nil {
			return err
		}
		if nouveau {
			dire("     %s (installé)", m.Nom)
		} else {
			dire("     %s (déjà à jour)", m.Nom)
		}
	}
	if d, err := json.MarshalIndent(etat, "", "  "); err == nil {
		_ = ecrire(cheminEtat, d)
	}

	dire("3/4  Réglages du jeu...")
	if r.Serveur.Adresse != "" {
		chemin := filepath.Join(o.Jeu, "servers.dat")
		existant, _ := os.ReadFile(chemin)
		// l'adresse a changé (serveur d'essai, puis le vrai) : l'ancienne entrée posée par l'installateur part
		if ancienne := etat["serveur"]; ancienne != "" && ancienne != r.Serveur.Adresse {
			existant = retirerServeur(existant, ancienne)
		}
		if err := ecrire(chemin, ajouterServeur(existant, r.Serveur.Nom, r.Serveur.Adresse)); err != nil {
			return err
		}
		etat["serveur"] = r.Serveur.Adresse
		if d, err := json.MarshalIndent(etat, "", "  "); err == nil {
			_ = ecrire(cheminEtat, d)
		}
		dire("     serveur %s (%s) dans la liste, pack de ressources accepté", r.Serveur.Nom, r.Serveur.Adresse)
	} else {
		dire("     pas d'adresse de serveur réglée : ajoute le serveur à la main dans le jeu")
	}
	if _, err := os.Stat(filepath.Join(o.Jeu, "options.txt")); err != nil {
		_ = ecrire(filepath.Join(o.Jeu, "options.txt"), []byte("lang:fr_fr\n"))
	}

	o.Nom = r.Nom
	dire("4/4  Profil « %s » dans le launcher...", r.Nom)
	if err := profil(r, *o, vf); err != nil {
		return err
	}
	return nil
}

func main() {
	preparerConsole()
	nettoyerAncienneVersion()
	var o Options
	sansLancer := flag.Bool("sans-lancer", false, "ne pas ouvrir le launcher à la fin")
	sansPause := flag.Bool("sans-pause", false, "ne pas attendre Entrée à la fin")
	sansMaj := flag.Bool("sans-maj", false, "ne pas chercher de nouvel installateur")
	sansRaccourci := flag.Bool("sans-raccourci", false, "ne pas créer le raccourci sur le bureau")
	flag.BoolVar(&o.Rapide, "rapide", false, "lancé par le raccourci : se ferme tout seul si tout va bien")
	flag.StringVar(&o.Minecraft, "minecraft", dossierMinecraft(), "dossier .minecraft du launcher")
	flag.StringVar(&o.Jeu, "dossier", "", "dossier du jeu (par défaut : à côté de .minecraft)")
	ouEst := flag.Bool("ou-est-le-launcher", false, "dire quel launcher Minecraft est trouvé, puis s'arrêter")
	flag.Parse()
	o.Lancer, o.Pause = !*sansLancer, !*sansPause

	var r Reglages
	if err := json.Unmarshal(reglagesInclus, &r); err != nil {
		fmt.Println("Réglages de l'installateur illisibles :", err)
		os.Exit(2)
	}
	src := sourcesParDefaut()
	if *ouEst {
		jeu := o.Jeu
		if jeu == "" {
			jeu = dossierJeu(r.Dossier)
		}
		if l, ok := trouverLauncher(jeu); ok {
			fmt.Printf("LAUNCHER %s (%s)\n", l.Nom(), l.Source)
			return
		}
		fmt.Println("LAUNCHER introuvable")
		os.Exit(3)
	}
	dire := func(f string, a ...any) { fmt.Printf(f+"\n", a...) }
	entree := bufio.NewReader(os.Stdin)
	attendre := func(ok bool) {
		if !o.Pause {
			return
		}
		if ok && o.Rapide {
			time.Sleep(3 * time.Second)
			return
		}
		fmt.Print("\nAppuie sur Entrée pour fermer.")
		_, _ = entree.ReadString('\n')
	}
	dire("=== %s : installation et mise à jour (installateur %s) ===\n", r.Nom, version)

	// un installateur plus récent est publié : il prend la place de celui-ci et reprend le travail
	if !*sansMaj && version != "dev" {
		if code, relance := seMettreAJour(src, dire); relance {
			os.Exit(code)
		}
	}

	jeuPrevu := o.Jeu
	if jeuPrevu == "" {
		jeuPrevu = dossierJeu(r.Dossier)
	}
	if launcherOuvert() {
		// on en profite pour retenir où il est : c'est celui que le joueur utilise
		if l, ok := launcherEnCours(); ok {
			retenirLauncher(jeuPrevu, l)
		}
		if o.Pause {
			dire("Le launcher Minecraft est ouvert : ferme-le (il réécrit ses profils en se fermant), puis appuie sur Entrée.")
			_, _ = entree.ReadString('\n')
		}
	}
	if err := installer(r, src, &o, dire); err != nil {
		dire("\nÇa n'a pas marché : %v.", err)
		attendre(false)
		os.Exit(1)
	}
	if !*sansRaccourci {
		if chemin, err := poserRaccourci(o.Jeu, o.Nom, lireLauncherRetenu(o.Jeu)); err != nil {
			dire("(Raccourci « %s » non créé : %v.)", o.Nom, err)
		} else if chemin != "" {
			dire("Raccourci « %s » sur le bureau : il met le jeu à jour puis ouvre le launcher. Utilise-le à chaque fois.", o.Nom)
		}
	}
	dire("\nC'est prêt. Dans le launcher, choisis le profil « %s » et clique sur Jouer.", o.Nom)
	if o.Lancer {
		l, ok := trouverLauncher(o.Jeu)
		if !ok && o.Pause {
			l, ok = demanderLauncher(entree, dire)
		}
		if !ok {
			dire("(Je n'ai pas trouvé le launcher Minecraft : ouvre-le toi-même.)")
		} else if err := ouvrirLauncher(l); err != nil {
			dire("(Le launcher ne s'est pas ouvert tout seul : %v.)", err)
		} else {
			retenirLauncher(o.Jeu, l)
			dire("Le launcher s'ouvre (%s)...", l.Nom())
		}
	}
	attendre(true)
}
