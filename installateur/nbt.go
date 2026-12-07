package main

import (
	"bytes"
	"encoding/binary"
	"errors"
	"io"
)

// Lecture et écriture du format NBT (non compressé), pour servers.dat : la liste des serveurs du jeu.

const (
	nbtFin = iota
	nbtOctet
	nbtCourt
	nbtEntier
	nbtLong
	nbtFlottant
	nbtDouble
	nbtOctets
	nbtTexte
	nbtListe
	nbtCompose
	nbtEntiers
	nbtLongs
)

// nbtValeur : une valeur NBT avec son type (les octets bruts pour les types qu'on ne touche pas).
type nbtValeur struct {
	Type   byte
	Brut   []byte               // nombres et tableaux : leurs octets tels quels
	Texte  string               // nbtTexte
	Liste  []nbtValeur          // nbtListe
	TypeEl byte                 // type des éléments d'une liste
	Champs map[string]nbtValeur // nbtCompose
	Ordre  []string             // ordre des champs d'un composé
}

func nbtLireTexte(r *bytes.Reader) (string, error) {
	var n uint16
	if err := binary.Read(r, binary.BigEndian, &n); err != nil {
		return "", err
	}
	b := make([]byte, n)
	if _, err := io.ReadFull(r, b); err != nil {
		return "", err
	}
	return string(b), nil
}

func nbtLire(r *bytes.Reader, t byte, profondeur int) (nbtValeur, error) {
	v := nbtValeur{Type: t}
	if profondeur > 64 {
		return v, errors.New("NBT trop profond")
	}
	prendre := func(n int) error {
		if n < 0 || n > r.Len() {
			return errors.New("NBT tronqué")
		}
		v.Brut = make([]byte, n)
		_, err := io.ReadFull(r, v.Brut)
		return err
	}
	tableau := func(taille int) error {
		var n int32
		if err := binary.Read(r, binary.BigEndian, &n); err != nil {
			return err
		}
		if n < 0 || int(n) > r.Len() {
			return errors.New("NBT tronqué")
		}
		entete := make([]byte, 4)
		binary.BigEndian.PutUint32(entete, uint32(n))
		if err := prendre(int(n) * taille); err != nil {
			return err
		}
		v.Brut = append(entete, v.Brut...)
		return nil
	}
	switch t {
	case nbtOctet:
		return v, prendre(1)
	case nbtCourt:
		return v, prendre(2)
	case nbtEntier, nbtFlottant:
		return v, prendre(4)
	case nbtLong, nbtDouble:
		return v, prendre(8)
	case nbtOctets:
		return v, tableau(1)
	case nbtEntiers:
		return v, tableau(4)
	case nbtLongs:
		return v, tableau(8)
	case nbtTexte:
		s, err := nbtLireTexte(r)
		v.Texte = s
		return v, err
	case nbtListe:
		te, err := r.ReadByte()
		if err != nil {
			return v, err
		}
		var n int32
		if err := binary.Read(r, binary.BigEndian, &n); err != nil {
			return v, err
		}
		if n < 0 || int(n) > r.Len()+1 {
			return v, errors.New("NBT tronqué")
		}
		v.TypeEl = te
		for i := int32(0); i < n; i++ {
			e, err := nbtLire(r, te, profondeur+1)
			if err != nil {
				return v, err
			}
			v.Liste = append(v.Liste, e)
		}
		return v, nil
	case nbtCompose:
		v.Champs = map[string]nbtValeur{}
		for {
			tc, err := r.ReadByte()
			if err != nil {
				return v, err
			}
			if tc == nbtFin {
				return v, nil
			}
			nom, err := nbtLireTexte(r)
			if err != nil {
				return v, err
			}
			e, err := nbtLire(r, tc, profondeur+1)
			if err != nil {
				return v, err
			}
			if _, deja := v.Champs[nom]; !deja {
				v.Ordre = append(v.Ordre, nom)
			}
			v.Champs[nom] = e
		}
	}
	return v, errors.New("type NBT inconnu")
}

func nbtEcrireTexte(w *bytes.Buffer, s string) {
	_ = binary.Write(w, binary.BigEndian, uint16(len(s)))
	w.WriteString(s)
}

func nbtEcrire(w *bytes.Buffer, v nbtValeur) {
	switch v.Type {
	case nbtTexte:
		nbtEcrireTexte(w, v.Texte)
	case nbtListe:
		te := v.TypeEl
		if len(v.Liste) > 0 {
			te = v.Liste[0].Type
		}
		w.WriteByte(te)
		_ = binary.Write(w, binary.BigEndian, int32(len(v.Liste)))
		for _, e := range v.Liste {
			nbtEcrire(w, e)
		}
	case nbtCompose:
		for _, nom := range v.Ordre {
			e := v.Champs[nom]
			w.WriteByte(e.Type)
			nbtEcrireTexte(w, nom)
			nbtEcrire(w, e)
		}
		w.WriteByte(nbtFin)
	default:
		w.Write(v.Brut)
	}
}

// nbtLireFichier lit un fichier NBT non compressé : un composé nommé à la racine.
func nbtLireFichier(donnees []byte) (nbtValeur, error) {
	r := bytes.NewReader(donnees)
	t, err := r.ReadByte()
	if err != nil || t != nbtCompose {
		return nbtValeur{}, errors.New("ce n'est pas un fichier NBT")
	}
	if _, err := nbtLireTexte(r); err != nil {
		return nbtValeur{}, err
	}
	return nbtLire(r, nbtCompose, 0)
}

func nbtEcrireFichier(v nbtValeur) []byte {
	var w bytes.Buffer
	w.WriteByte(nbtCompose)
	nbtEcrireTexte(&w, "")
	nbtEcrire(&w, v)
	return w.Bytes()
}

func nbtTexteV(s string) nbtValeur { return nbtValeur{Type: nbtTexte, Texte: s} }

func (v *nbtValeur) poser(nom string, e nbtValeur) {
	if v.Champs == nil {
		v.Champs = map[string]nbtValeur{}
	}
	if _, deja := v.Champs[nom]; !deja {
		v.Ordre = append(v.Ordre, nom)
	}
	v.Champs[nom] = e
}

// ajouterServeur ajoute (ou met à jour) un serveur dans servers.dat ; les autres serveurs du joueur sont gardés.
// Le pack de ressources du serveur est accepté d'avance (acceptTextures = 1).
func ajouterServeur(existant []byte, nom, adresse string) []byte {
	racine := nbtValeur{Type: nbtCompose}
	if len(existant) > 0 {
		if lu, err := nbtLireFichier(existant); err == nil {
			racine = lu
		}
	}
	liste := racine.Champs["servers"]
	if liste.Type != nbtListe {
		liste = nbtValeur{Type: nbtListe, TypeEl: nbtCompose}
	}
	nouveau := nbtValeur{Type: nbtCompose}
	nouveau.poser("name", nbtTexteV(nom))
	nouveau.poser("ip", nbtTexteV(adresse))
	nouveau.poser("acceptTextures", nbtValeur{Type: nbtOctet, Brut: []byte{1}})
	trouve := false
	for i, s := range liste.Liste {
		if s.Type == nbtCompose && s.Champs["ip"].Texte == adresse {
			s.poser("name", nbtTexteV(nom))
			s.poser("acceptTextures", nbtValeur{Type: nbtOctet, Brut: []byte{1}})
			liste.Liste[i] = s
			trouve = true
		}
	}
	if !trouve {
		// en tête de liste : c'est le premier serveur que le joueur voit
		liste.Liste = append([]nbtValeur{nouveau}, liste.Liste...)
	}
	racine.poser("servers", liste)
	return nbtEcrireFichier(racine)
}

// retirerServeur enlève de servers.dat le serveur à cette adresse (posé par une version précédente de l'installateur).
func retirerServeur(existant []byte, adresse string) []byte {
	racine, err := nbtLireFichier(existant)
	if err != nil {
		return existant
	}
	liste := racine.Champs["servers"]
	if liste.Type != nbtListe {
		return existant
	}
	gardes := liste.Liste[:0:0]
	for _, s := range liste.Liste {
		if s.Type == nbtCompose && s.Champs["ip"].Texte == adresse {
			continue
		}
		gardes = append(gardes, s)
	}
	liste.Liste = gardes
	racine.poser("servers", liste)
	return nbtEcrireFichier(racine)
}
