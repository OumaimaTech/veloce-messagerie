# ⚡ Veloce

Application de messagerie pour ordinateur, en Java : discussions en temps réel, groupes, partage de fichiers, appels audio et appels vidéo.

![Une discussion dans Veloce](docs/captures/4-chat.png)

## Fonctionnalités

**Discuter**
- Messages en temps réel, statut en ligne et indicateur « en train d'écrire »
- Réponses, transferts, réactions et messages épinglés ou favoris
- Messages vocaux, pièces jointes et partage de contacts
- Groupes, recherche et discussions archivées

**Appeler**
- Appels audio et vidéo, avec coupure du micro et de la caméra

**Personnaliser**
- Photo de profil, contacts et notifications sur le bureau

| Accueil | Appel vidéo |
|---|---|
| ![Écran d'accueil](docs/captures/3-accueil.png) | ![Appel vidéo, avec des images de test](docs/captures/6-appel-video.png) |

*Captures réalisées en mode démo, avec des comptes et des images fictifs.*

## Versions

| Version | Contenu |
|---|---|
| [v2.0](https://github.com/OumaimaTech/veloce-messagerie/tree/v2.0) | Groupes, fichiers, messages vocaux, réactions, recherche, notifications |
| [v1.0](https://github.com/OumaimaTech/veloce-messagerie/tree/v1.0) | Messagerie en temps réel, appels audio et vidéo |

## Lancer Veloce

Il faut un JDK 21 ou plus récent.

```sh
git clone https://github.com/OumaimaTech/veloce-messagerie.git
cd veloce-messagerie
java Veloce.java
```

Le premier lancement télécharge les dépendances, démarre le serveur et ouvre deux fenêtres. Il suffit de créer un compte dans chacune.

### Sur deux ordinateurs du même réseau

Remplacer `192.168.1.20` par l'adresse IP de l'ordinateur qui héberge le serveur. Sur cet ordinateur :

```sh
bash scripts/certificat-v1.sh 192.168.1.20
java Veloce.java hote 192.168.1.20
```

Copier `tls-v1/client.p12` dans un dossier `tls-v1` sur le second ordinateur, puis y lancer :

```sh
java Veloce.java client 192.168.1.20
```

Les ports TCP 5910 (messages), 5911 (audio) et 5912 (vidéo) doivent être ouverts. Le fichier `serveur.p12` ne doit pas être partagé.

## Tests

`./mvnw clean verify` (ou `.\mvnw.cmd clean verify` sous Windows) lance les 160 tests automatisés.

## Architecture

| Module | Rôle |
|---|---|
| `client` | Application JavaFX et client réseau |
| `serveur` | Connexions, authentification et relais des appels |
| `messagerie` | Messages, groupes et historique dans SQLite |
| `audio` | Micro et haut-parleurs |
| `video` | Webcam, compression et affichage des images |
| `commun` | Protocole et classes partagés |

![Diagramme de déploiement](docs/diagramme-deploiement.png)

Autres diagrammes : [classes](docs/diagramme-classes.png), [interface](docs/diagramme-classes-interface.png), [cas d'utilisation](docs/diagramme-cas-utilisation.png).

**Technologies :** Java 21, JavaFX, sockets TCP, TLS, SQLite, JavaCV, Maven, JUnit

## Sécurité et limites

- Les messages passent par TLS et les mots de passe sont stockés sous forme d'empreinte PBKDF2.
- Le son et la vidéo des appels ne sont pas chiffrés.
- Le certificat et sa clé fournis dans le dépôt servent uniquement aux tests en local. Il faut les remplacer pour tout autre usage.
- C'est un projet pédagogique, à utiliser sur un réseau privé avec des comptes de test.

## Équipe

Projet réalisé à cinq, dans le cadre du cycle d'ingénieur à l'ENSI.

| Membre | Partie |
|---|---|
| **Oumaima Ettalhi** | Cheffe de projet, développement principal de la V2, interface JavaFX |
| Ahlam | Réseau, sessions et sécurité |
| Loubna Mekkaoui | Messages, groupes et base de données |
| Akram Belhaj | Audio et gestion des appels |
| Achraf El Badre | Vidéo et relais des flux |
