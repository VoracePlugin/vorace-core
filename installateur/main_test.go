package main

import (
	"crypto/sha256"
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// Un faux Internet : Fabric, Modrinth et le dépôt du mod.
func fauxServeur(t *testing.T, versionMod string, adresseServeur string) (*httptest.Server, Sources) {
	t.Helper()
	jarMod := []byte("jar du mod " + versionMod)
	jarApi := []byte("jar de fabric api")
	s256 := sha256.Sum256(jarMod)
	s512 := sha512.Sum512(jarApi)
	mux := http.NewServeMux()
	var srv *httptest.Server
	mux.HandleFunc("/fabric/v2/versions/loader/1.21.4", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprint(w, `[{"loader":{"version":"0.99.0-beta","stable":false}},{"loader":{"version":"0.20.1","stable":true}}]`)
	})
	mux.HandleFunc("/fabric/v2/versions/loader/1.21.4/0.20.1/profile/json", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprint(w, `{"id":"fabric-loader-0.20.1-1.21.4","inheritsFrom":"1.21.4","mainClass":"net.fabricmc.loader.impl.launch.knot.KnotClient"}`)
	})
	mux.HandleFunc("/modrinth/v2/project/fabric-api/version", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Query().Get("game_versions") != `["1.21.4"]` || r.URL.Query().Get("loaders") != `["fabric"]` || r.Header.Get("User-Agent") == "" {
			http.Error(w, "mauvaise demande", 400)
			return
		}
		fmt.Fprintf(w, `[{"version_type":"release","files":[{"url":"%s/cdn/fabric-api-0.119.4.jar","filename":"fabric-api-0.119.4+1.21.4.jar","primary":true,"hashes":{"sha512":"%s"}}]}]`,
			srv.URL, hex.EncodeToString(s512[:]))
	})
	mux.HandleFunc("/cdn/fabric-api-0.119.4.jar", func(w http.ResponseWriter, r *http.Request) { w.Write(jarApi) })
	mux.HandleFunc("/depot/mod/dernier.json", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"version":"%s","fichier":"mod/vorace-client-%s.jar","sha256":"%s"}`, versionMod, versionMod, hex.EncodeToString(s256[:]))
	})
	mux.HandleFunc("/depot/mod/vorace-client-"+versionMod+".jar", func(w http.ResponseWriter, r *http.Request) { w.Write(jarMod) })
	mux.HandleFunc("/depot/installateur.json", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"nom":"Babel","dossier":".babel","minecraft":"1.21.4","memoire":"6G","serveur":{"nom":"Babel","adresse":"%s"},"mods":["fabric-api"]}`, adresseServeur)
	})
	srv = httptest.NewServer(mux)
	t.Cleanup(srv.Close)
	return srv, Sources{Depot: srv.URL + "/depot", Fabric: srv.URL + "/fabric", Modrinth: srv.URL + "/modrinth"}
}

func reglagesEssai(t *testing.T) Reglages {
	var r Reglages
	if err := json.Unmarshal(reglagesInclus, &r); err != nil {
		t.Fatal(err)
	}
	return r
}

func TestInstallation(t *testing.T) {
	racine := t.TempDir()
	mc, jeu := filepath.Join(racine, ".minecraft"), filepath.Join(racine, ".babel")
	os.MkdirAll(mc, 0o755)
	os.WriteFile(filepath.Join(mc, "launcher_profiles.json"),
		[]byte(`{"profiles":{"abc":{"name":"","type":"latest-release","lastUsed":"2026-01-01T00:00:00.000Z"}},"settings":{"keepLauncherOpen":true},"version":3}`), 0o644)
	_, src := fauxServeur(t, "0.1.0", "jouer.babel.example:25565")
	var journal []string
	dire := func(f string, a ...any) { journal = append(journal, fmt.Sprintf(f, a...)) }
	o := Options{Minecraft: mc, Jeu: jeu}
	if err := installer(reglagesEssai(t), src, &o, dire); err != nil {
		t.Fatalf("installation : %v\n%s", err, strings.Join(journal, "\n"))
	}
	for _, f := range []string{
		filepath.Join(mc, "versions", "fabric-loader-0.20.1-1.21.4", "fabric-loader-0.20.1-1.21.4.json"),
		filepath.Join(mc, "versions", "fabric-loader-0.20.1-1.21.4", "fabric-loader-0.20.1-1.21.4.jar"),
		filepath.Join(jeu, "mods", "vorace-client-0.1.0.jar"),
		filepath.Join(jeu, "mods", "fabric-api-0.119.4+1.21.4.jar"),
		filepath.Join(jeu, "servers.dat"),
		filepath.Join(jeu, "options.txt"),
		filepath.Join(mc, "launcher_profiles.json.avant-babel"),
	} {
		if _, err := os.Stat(f); err != nil {
			t.Errorf("fichier attendu absent : %s", f)
		}
	}
	// le profil : ajouté sans rien perdre du reste
	var p map[string]any
	d, _ := os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	if err := json.Unmarshal(d, &p); err != nil {
		t.Fatal(err)
	}
	profils := p["profiles"].(map[string]any)
	babel, ok := profils["vorace-babel"].(map[string]any)
	if !ok || babel["lastVersionId"] != "fabric-loader-0.20.1-1.21.4" || babel["gameDir"] != jeu || babel["name"] != "Babel" ||
		!strings.Contains(babel["javaArgs"].(string), "-Xmx6G") {
		t.Errorf("profil Babel incorrect : %v", babel)
	}
	if _, ok := profils["abc"]; !ok || p["settings"].(map[string]any)["keepLauncherOpen"] != true || fmt.Sprint(p["version"]) != "3" {
		t.Errorf("le reste de launcher_profiles.json a été abîmé : %s", d)
	}
	// le serveur
	sd, _ := os.ReadFile(filepath.Join(jeu, "servers.dat"))
	lu, err := nbtLireFichier(sd)
	if err != nil || len(lu.Champs["servers"].Liste) != 1 || lu.Champs["servers"].Liste[0].Champs["ip"].Texte != "jouer.babel.example:25565" ||
		lu.Champs["servers"].Liste[0].Champs["acceptTextures"].Brut[0] != 1 {
		t.Errorf("servers.dat incorrect : %v %v", err, lu)
	}

	// relancé : rien n'est retéléchargé, rien n'est en double
	journal = nil
	created := babel["created"]
	if err := installer(reglagesEssai(t), src, &o, dire); err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(strings.Join(journal, "\n"), "vorace-client-0.1.0.jar (déjà à jour)") {
		t.Errorf("le mod aurait dû être déjà à jour :\n%s", strings.Join(journal, "\n"))
	}
	d, _ = os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	json.Unmarshal(d, &p)
	if len(p["profiles"].(map[string]any)) != 2 || p["profiles"].(map[string]any)["vorace-babel"].(map[string]any)["created"] != created {
		t.Errorf("profil en double ou date de création perdue : %s", d)
	}
	sd, _ = os.ReadFile(filepath.Join(jeu, "servers.dat"))
	if lu, _ := nbtLireFichier(sd); len(lu.Champs["servers"].Liste) != 1 {
		t.Errorf("serveur en double")
	}

	// nouvelle version du mod : l'ancienne est retirée
	_, src2 := fauxServeur(t, "0.2.0", "jouer.babel.example:25565")
	if err := installer(reglagesEssai(t), src2, &o, dire); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(filepath.Join(jeu, "mods", "vorace-client-0.2.0.jar")); err != nil {
		t.Errorf("nouvelle version du mod absente")
	}
	if _, err := os.Stat(filepath.Join(jeu, "mods", "vorace-client-0.1.0.jar")); err == nil {
		t.Errorf("l'ancienne version du mod est restée")
	}
}

func TestEmpreinteRefusee(t *testing.T) {
	racine := t.TempDir()
	mc, jeu := filepath.Join(racine, ".minecraft"), filepath.Join(racine, ".babel")
	os.MkdirAll(mc, 0o755)
	_, src := fauxServeur(t, "0.1.0", "")
	etat := map[string]string{}
	m, err := modVorace(src)
	if err != nil {
		t.Fatal(err)
	}
	m.Empreinte = strings.Repeat("0", 64)
	if _, err := installerMod(m, jeu, etat); err == nil {
		t.Errorf("un mod dont l'empreinte ne correspond pas doit être refusé")
	}
	if _, err := os.Stat(filepath.Join(jeu, "mods", m.Nom)); err == nil {
		t.Errorf("le fichier refusé a quand même été écrit")
	}
}

func TestMinecraftAbsent(t *testing.T) {
	_, src := fauxServeur(t, "0.1.0", "")
	err := installer(reglagesEssai(t), src, &Options{Minecraft: filepath.Join(t.TempDir(), "absent"), Jeu: t.TempDir()}, func(string, ...any) {})
	if err == nil || !strings.Contains(err.Error(), "n'est pas installé") {
		t.Errorf("message attendu quand Minecraft n'est pas installé, reçu : %v", err)
	}
}

func TestServeursGardes(t *testing.T) {
	// un servers.dat du joueur avec un serveur à lui et des champs qu'on ne connaît pas : tout est gardé
	autre := nbtValeur{Type: nbtCompose}
	autre.poser("name", nbtTexteV("Mon serveur"))
	autre.poser("ip", nbtTexteV("ailleurs.example"))
	autre.poser("icon", nbtTexteV("aW1hZ2U="))
	autre.poser("hidden", nbtValeur{Type: nbtOctet, Brut: []byte{0}})
	racine := nbtValeur{Type: nbtCompose}
	racine.poser("servers", nbtValeur{Type: nbtListe, TypeEl: nbtCompose, Liste: []nbtValeur{autre}})
	res := ajouterServeur(nbtEcrireFichier(racine), "Babel", "jouer.babel.example")
	lu, err := nbtLireFichier(res)
	if err != nil {
		t.Fatal(err)
	}
	l := lu.Champs["servers"].Liste
	if len(l) != 2 || l[0].Champs["ip"].Texte != "jouer.babel.example" || l[1].Champs["name"].Texte != "Mon serveur" || l[1].Champs["icon"].Texte != "aW1hZ2U=" {
		t.Errorf("serveurs du joueur perdus : %+v", l)
	}
	// fichier abîmé : on repart d'une liste propre au lieu d'échouer
	if lu, err := nbtLireFichier(ajouterServeur([]byte{1, 2, 3}, "Babel", "x")); err != nil || len(lu.Champs["servers"].Liste) != 1 {
		t.Errorf("servers.dat abîmé mal géré")
	}
}

func TestTrouvaillesLauncher(t *testing.T) {
	existe := func(c string) bool {
		c = strings.ReplaceAll(c, "/", `\`) // essais sous Linux : filepath.Join met des « / »
		return c == `D:\XboxGames\Minecraft Launcher\Content\Minecraft.exe` || c == `E:\Jeux\Minecraft Launcher\MinecraftLauncher.exe` ||
			c == `C:\Users\a\Desktop\Minecraft Launcher.lnk`
	}
	sortie := "\ufeffR|C:\\Program Files (x86)\\Minecraft Launcher\n" +
		"L|C:\\Users\\a\\Desktop\\Minecraft Launcher.lnk\n" +
		"R|\"E:\\Jeux\\Minecraft Launcher\\MinecraftLauncher.exe\",0\n" +
		"R|D:\\XboxGames\\Minecraft Launcher\n" +
		"R|E:\\Jeux\\Minecraft Launcher\n" +
		"bruit sans barre\n"
	l := lireTrouvailles(sortie, existe)
	if len(l) != 3 || l[0].Chemin != `E:\Jeux\Minecraft Launcher\MinecraftLauncher.exe` || !strings.HasSuffix(l[1].Chemin, "Minecraft.exe") || l[2].Source != "raccourci" {
		t.Errorf("trouvailles mal lues : %+v", l)
	}
	// un launcher ouvert passe avant tout, puis le Store
	l = lireTrouvailles("R|D:\\XboxGames\\Minecraft Launcher\nA|Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft\nP|E:\\Jeux\\Minecraft Launcher\\MinecraftLauncher.exe\n", existe)
	if len(l) != 3 || l[0].Source != "ouvert" || l[1].Appli != "Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft" {
		t.Errorf("ordre de préférence : %+v", l)
	}
	if lireTrouvailles("A|pas une appli\nR|C:\\nulle part\n", existe) != nil {
		t.Errorf("trouvailles inexistantes gardées")
	}
}

func TestLauncherRetenu(t *testing.T) {
	jeu := t.TempDir()
	exe := filepath.Join(jeu, "MinecraftLauncher.exe")
	os.WriteFile(exe, []byte("x"), 0o644)
	retenirLauncher(jeu, Lanceur{Chemin: exe})
	if l, ok := trouverLauncher(jeu); !ok || l.Chemin != exe {
		t.Errorf("launcher retenu non relu : %+v", l)
	}
	retenirLauncher(jeu, Lanceur{Appli: "Fam_x!Minecraft"})
	if l := lireLauncherRetenu(jeu); l.Appli != "Fam_x!Minecraft" {
		t.Errorf("appli retenue non relue : %+v", l)
	}
	if c := nettoyerChemin(`  "C:\Mes jeux\Minecraft Launcher\MinecraftLauncher.exe"  ` + "\r\n"); c != `C:\Mes jeux\Minecraft Launcher\MinecraftLauncher.exe` {
		t.Errorf("chemin glissé mal nettoyé : %q", c)
	}
}

func TestAdresseServeurChangee(t *testing.T) {
	racine := t.TempDir()
	mc, jeu := filepath.Join(racine, ".minecraft"), filepath.Join(racine, ".babel")
	os.MkdirAll(mc, 0o755)
	dire := func(string, ...any) {}
	_, src := fauxServeur(t, "0.1.0", "localhost")
	o := Options{Minecraft: mc, Jeu: jeu}
	if err := installer(reglagesEssai(t), src, &o, dire); err != nil {
		t.Fatal(err)
	}
	_, src2 := fauxServeur(t, "0.1.0", "jouer.babel.example")
	if err := installer(reglagesEssai(t), src2, &o, dire); err != nil {
		t.Fatal(err)
	}
	d, _ := os.ReadFile(filepath.Join(jeu, "servers.dat"))
	lu, err := nbtLireFichier(d)
	if err != nil {
		t.Fatal(err)
	}
	l := lu.Champs["servers"].Liste
	if len(l) != 1 || l[0].Champs["ip"].Texte != "jouer.babel.example" {
		t.Errorf("l'ancienne adresse devait partir : %+v", l)
	}
}

func TestNouvelInstallateur(t *testing.T) {
	neuf := []byte("installateur 2")
	s := sha256.Sum256(neuf)
	mux := http.NewServeMux()
	mux.HandleFunc("/depot/installateur/dernier.json", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"version":"2","fichier":"installateur/Babel-Installateur.exe","sha256":"%s"}`, hex.EncodeToString(s[:]))
	})
	mux.HandleFunc("/depot/installateur/Babel-Installateur.exe", func(w http.ResponseWriter, r *http.Request) { w.Write(neuf) })
	srv := httptest.NewServer(mux)
	defer srv.Close()
	src := Sources{Depot: srv.URL + "/depot"}
	moi := filepath.Join(t.TempDir(), "Babel.exe")
	os.WriteFile(moi, []byte("installateur 1"), 0o755)
	d, ok := nouvelInstallateur(src, moi)
	if !ok || string(d) != string(neuf) {
		t.Fatalf("nouvel installateur non trouvé")
	}
	if err := remplacerExecutable(moi, d); err != nil {
		t.Fatal(err)
	}
	if lu, _ := os.ReadFile(moi); string(lu) != string(neuf) {
		t.Errorf("installateur non remplacé")
	}
	if _, ok := nouvelInstallateur(src, moi); ok {
		t.Errorf("déjà à jour : rien à télécharger")
	}
}
