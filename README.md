<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/brand/banner-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="assets/brand/banner-light.png">
  <img alt="le bon container. Il a la tête de l'emploi. MCP server, headed Chromium, Docker." src="assets/brand/banner-light.png" width="100%">
</picture>

**Français** · [English](README.en.md)

# le bon container

**Il a la tête de l'emploi.**

Explorer les annonces [Leboncoin](https://www.leboncoin.fr) avec une IA, dans un
vrai navigateur, à travers [MCP](https://modelcontextprotocol.io).

![build](https://github.com/pharaphara/le-bon-container/actions/workflows/build.yml/badge.svg)

Vous parlez à votre assistant en français, il se sert de Leboncoin comme vous le
feriez, dans un vrai navigateur et avec votre propre session. Il sait **sonder un
marché**, **creuser une annonce**, **lire votre messagerie** et **répondre dans une
conversation**, assez bien pour mener une négociation sur un objet.

Une application à installer sur votre machine, ou un conteneur si vous préférez.
Quatorze outils, et des réponses faites pour être lues par un assistant : les repères
d'abord, un tableau compact ensuite, le détail complet sur le disque, et des numéros
qui ne bougent jamais.

**S'en servir**
[Ce qu'on peut en faire](#ce-quon-peut-en-faire) ·
[Trois façons de l'utiliser](#trois-façons-de-lutiliser) ·
[Les outils](#les-outils)

**L'installer**
[Installation](#installation) ·
[Brancher un client](#brancher-un-client) ·
[Configuration](#configuration)

**Comprendre**
[Comment ça marche](#comment-ça-marche) ·
[La messagerie, et ce qu'elle refuse de faire](#la-messagerie-et-ce-quelle-refuse-de-faire) ·
[Aucun déguisement](#aucun-déguisement-jamais) ·
[Feuille de route](#feuille-de-route)

## Ce qu'on peut en faire

Six usages, du plus courant au plus engageant. Pour chacun : ce que vous dites, ce
que l'assistant appelle, et ce qui revient. Les exemples sont dans le format
des réponses, parfois raccourcies, avec des contenus inventés.

Les catégories et les valeurs de filtres se disent avec les mots du site
(« Voitures », « électrique », « particulier »). Les outils répondent en anglais,
comme le code. Seule la documentation est bilingue.

### 1. Prendre la température d'un marché

> « Combien se vend un VTT électrique d'occasion autour de Rodez, à moins de
> 1 500 € ? »

L'assistant appelle `search`, qui ramène une centaine d'annonces en un rendu de page
et un appel, puis `stats` s'il veut un prix médian par marque ou par année.

```
search "vtt-electrique-8778" | 47 announced | 46 collected | 1 calls
prices: median 915 €, middle half 500 € to 1 250 €, range 30 € to 1 500 €
market: 45 private, 1 pro, median age 118 d, 6 bumped since first posted
---
  n      price  place              age   by   title
  1    1 050 €  Auriac-Lagast (1…  14 j  P    VTT electrique
  2      800 €  Rodez (12)         50 j  P    Vtt electrique giant
  3    1 400 €  Nauviale (12)      30 j  P    Vtt electrique
  …
!! condition the site applied: global_BDC
- more: results(offset=25) for the remaining 21
```

Ce qui compte est au-dessus du tableau : la médiane, la moitié centrale des prix,
l'âge médian des annonces, et combien ont été remontées, ce qui dit qu'un prix
demandé ne passe pas. Les lignes `!!` disent ce que le site a fait de votre demande
sans vous prévenir.

### 2. Trier et creuser, sans rien redemander au site

> « Montre-moi seulement les particuliers à moins de 1 000 €, du moins cher au plus
> cher. Et détaille-moi le 7. »

`results` filtre et trie ce qui est déjà sur le disque, autant de fois qu'on veut.
`ad` rend tout ce que le site sait d'une annonce : description entière, attributs,
vendeur, nombre de photos. **Aucun des deux ne touche au réseau**, parce que la liste
des résultats porte déjà tout. Et le 7 reste le 7 : un numéro est donné la première
fois qu'une annonce est vue et ne change plus, même après un tri.

### 3. Vérifier qu'une annonce tient toujours

> « Le 7 est-il encore en vente, et au même prix ? »

`ad(number=7, refresh=true)` retourne voir la page de l'annonce et dit ce qui a
changé depuis la collecte :

```
!! changed since it was collected: price: 1 050 € becomes 950 €
```

C'est la seule chose qu'une visite apprend en plus : si le prix a bougé, ou si c'est
vendu.

### 4. Lire sa messagerie

> « Est-ce que quelqu'un m'a répondu ? »

`threads` liste les conversations du compte connecté dans le navigateur :

```
read from the site | 2 conversations | autonomy: full | 0 of 3 new conversations used today
---
  n  with                 read    last  by     about
  1  Camille                 -     3 h  ?      Table en chêne avec rallonges
  2  Dominique               4    12 j  YOU    Lampe de bureau
```

Puis `thread(number=1)` ouvre une conversation, chaque message étiqueté par son
auteur :

```
with Camille | ad 1000000001 | 4 messages
about: Table en chêne avec rallonges
[1] YOU   2026-03-02T15:20:09+0000
    Bonjour, votre table est-elle toujours disponible ?
[2] them  2026-03-02T15:21:27+0000
    Bonjour, oui toujours disponible. On l'a depuis six ans.
[3] YOU   2026-03-10T15:59:47+0000
    Merci. Mon offre à 300 € reste valable si vous ne trouvez pas preneur.
[4] them  2026-03-10T18:25:24+0000
    D'accord, bonne soirée
they wrote last, about 3 h ago.
- to answer: reply(number=1, seen=4, text=…)
- facts here are only what they wrote to you and what their own photos show.
```

Trois étiquettes, et la troisième compte : `YOU`, `them`, et `site` pour les messages
que la plateforme envoie d'elle-même (« votre offre a bien été envoyée »). Ceux-là ne
sont les mots de personne, et l'assistant ne doit pas les citer comme tels.

### 5. Répondre, et tenir une négociation

> « Réponds-lui que je passe samedi matin si ça lui va. »

`reply` envoie **un** message dans une conversation qui existe :

```
reply | ok | 4 to 5 messages | 27772 ms
sent, one copy only. The conversation now has 5 messages.
```

Le message est tapé dans la page, le bouton est cliqué par son nom, puis la
conversation est relue et les messages recomptés : c'est ce recomptage qui dit
« envoyé », pas le clic. L'outil refuse de lui-même dans trois cas, avant de taper
quoi que ce soit : si le dernier message est déjà le vôtre (deux d'affilée, ça se lit
comme de l'empressement), si la conversation a bougé depuis votre lecture, ou si ce
texte exact vient déjà de partir. `sent` montre tout ce qui est parti d'ici, texte
intégral, échecs compris.

Une règle qu'aucun code ne peut tenir à la place de l'assistant, et qui est écrite
là où il la relit à chaque tour : **on n'énonce jamais un fait faux.** Pas de
concurrent inventé, pas de délai inventé. Les seuls faits d'une négociation sont ce
que l'autre a écrit et ce que montrent ses photos.

### 6. Écrire à un vendeur pour la première fois

> « Demande au vendeur de l'annonce 3 si elle est toujours disponible. »

`contact` ouvre **une** conversation sur une annonce. C'est le seul outil plafonné :
trois nouvelles conversations par jour, jamais deux fois la même annonce, parce que
beaucoup de messages dans un fil c'est une négociation et beaucoup de fils ouverts
chez des inconnus c'est du spam.

C'est aussi le moins éprouvé, et autant le savoir : lire et répondre ont été mesurés
de bout en bout sur le vrai site, alors que le premier contact l'est jusqu'au bouton
« Contacter » et pas au-delà. Commencez par `contact(dry=true)`, qui va jusqu'au
bouton et ne clique sur rien. Le détail est dans [ce qui a été mesuré et ce qui ne
l'a pas été](#la-messagerie-et-ce-quelle-refuse-de-faire).

### Et quand quelque chose cloche

| Ce que vous voyez | Ce que ça veut dire | Quoi faire |
|---|---|---|
| `state: wall` | Le site demande de prouver qu'on est humain. | Ouvrir le navigateur, passer le contrôle à la main, relancer. Ne pas insister. |
| Une recherche revient trop large | Le site a ignoré un filtre sans le dire. | `filters` compare l'adresse demandée à ce que le site en a gardé. |
| `unknown_structure` | Une page n'a pas été reconnue. **Ce n'est pas une boîte vide.** | Relancer avec `debug=true`, qui écrit ce que la page portait. |
| `not_sent` | Le clic a eu lieu et rien n'est parti. | Relire la conversation, puis réessayer. |
| `unconfirmed` | L'envoi est peut-être parti. | Regarder la conversation de ses yeux. **Ne pas renvoyer.** |
| « accès temporairement restreint » | Le site a mis l'adresse au coin. | Arrêter, attendre. Cliquer n'y change rien. |

`status` dit comment tout est câblé, et `status(browser=true)` demande au navigateur
ce qu'il annonce de lui-même.

## Trois façons de l'utiliser

Le même outil, trois installations, selon l'endroit où vous voulez que le navigateur
vive.

| | Sur votre ordinateur | En conteneur, à la maison | Avec votre propre navigateur |
|---|---|---|---|
| Pour qui | Vous seul, sur votre poste. | Un serveur, un NAS, plusieurs clients. | Qui a déjà un Chromium connecté quelque part. |
| Ce qu'on installe | Un `.msi` ou un `.dmg`, environ 100 Mo. | `docker compose up -d`, une image de 2,2 Go. | L'un ou l'autre, plus `LBC_CDP_URL`. |
| Le navigateur | Le Chrome ou l'Edge déjà sur la machine. | Un Chromium dans le conteneur. | Le vôtre, avec sa session. |
| Où passer le contrôle | Dans la fenêtre qui s'ouvre. | Sur <http://localhost:7900>. | Dans votre navigateur. |
| Comment l'assistant lui parle | Il le lance lui-même (`--stdio`). | En HTTP, sur le port 8788. | Selon l'installation choisie. |
| Reste allumé | Le temps de la conversation. | Tout le temps, session au chaud. | Selon l'installation choisie. |
| Où mettre un réglage | `settings.yaml` | `compose.yaml` | L'un ou l'autre. |

Dans le doute : sur votre ordinateur si vous vous en servez de temps en temps, en
conteneur si plusieurs assistants doivent partager la même session ou si vous voulez
qu'il tourne sans votre poste allumé.

Dans les trois cas, **une chose vous revient, une fois** : ouvrir le navigateur,
passer le contrôle anti-robot s'il apparaît, et vous connecter à votre compte si vous
voulez la messagerie. Le profil s'en souvient ensuite.

## Installation

Deux façons, et la première ne demande rien d'autre que l'application elle-même.

### Sur votre ordinateur, Windows ou Mac

Trois étapes, aucune ligne de commande.

**1. Téléchargez le fichier qui correspond à votre machine.**

| Votre machine | Le fichier |
|---|---|
| Windows | [l'installeur `.msi`](https://github.com/pharaphara/le-bon-container/releases/download/edge/le-bon-container-edge-windows-x64.msi) |
| Mac avec une puce Apple, M1 à M4 | [`le-bon-container-macos-arm64.dmg`](https://github.com/pharaphara/le-bon-container/releases/download/edge/le-bon-container-edge-macos-arm64.dmg) |
| Mac avec un processeur Intel | [`le-bon-container-macos-x64.dmg`](https://github.com/pharaphara/le-bon-container/releases/download/edge/le-bon-container-edge-macos-x64.dmg) |

Si vous ne savez pas quel Mac vous avez : menu Pomme, « À propos de ce Mac ». Une
ligne « Puce » veut dire Apple, une ligne « Processeur » veut dire Intel.

Il n'y a rien d'autre à installer avant : ni Docker, ni Java. Comptez une centaine
de mégaoctets à télécharger, et autant sur le disque.

**2. Ouvrez-le, et passez l'avertissement du système.**

Il y en aura un, et ce n'est pas le signe que quelque chose cloche : ce logiciel
n'est signé par aucun compte développeur payant, et les deux systèmes traitent cela
comme n'importe quel programme qu'ils ne connaissent pas.

- **Windows** : double-cliquez sur le `.msi`. Si « Windows a protégé votre
  ordinateur » apparaît, cliquez « Informations complémentaires », puis « Exécuter
  quand même ». Aucun mot de passe administrateur n'est demandé : l'installation se
  fait pour votre compte.
- **Mac** : ouvrez le `.dmg`, glissez l'application dans Applications, puis
  lancez-la. macOS refuse au premier essai. Ouvrez alors Réglages Système,
  Confidentialité et sécurité, descendez tout en bas, et cliquez « Ouvrir quand
  même ».

**3. Dites à votre assistant où le trouver.**

Cet outil ne se pilote pas tout seul : il met quatorze outils à la disposition d'un
assistant qui sait parler [MCP](https://modelcontextprotocol.io), Claude en
application de bureau par exemple. Dans la configuration des serveurs MCP de votre
assistant, ajoutez ceci.

Sur Windows, en remplaçant `VOUS` par votre nom d'utilisateur :

```json
{ "mcpServers": { "lbc": {
  "command": "C:\\Users\\VOUS\\AppData\\Local\\le-bon-container\\le-bon-container.exe",
  "args": ["--stdio"] } } }
```

Sur Mac :

```json
{ "mcpServers": { "lbc": {
  "command": "/Applications/le-bon-container.app/Contents/MacOS/le-bon-container",
  "args": ["--stdio"] } } }
```

Redémarrez l'assistant, et vous pouvez lui demander, en français : « cherche des
VTT électriques à moins de 1 500 € autour de Rodez ». Vous n'avez rien à lancer
vous-même : c'est l'assistant qui démarre l'outil quand il en a besoin, et qui
l'arrête avec lui.

**Une chose doit déjà être sur la machine** : Google Chrome, Microsoft Edge ou
Chromium. L'outil se sert du navigateur que vous avez plutôt que d'en télécharger
un à lui, et ce n'est pas une économie : [c'est ce qui fait la différence entre
lire le site et se faire
arrêter](#comment-le-navigateur-est-démarré-et-pourquoi-ça-compte-plus-que-tout).

### La première fois, un clic qui vous revient

Au démarrage, une fenêtre de navigateur s'ouvre toute seule. Allez sur
[leboncoin.fr](https://www.leboncoin.fr) dedans, et si le site affiche un contrôle
« je ne suis pas un robot », passez-le. Connectez-vous à votre compte si vous le
souhaitez.

C'est la seule chose qu'aucun logiciel ne devrait faire à votre place, et ce projet
ne la contourne pas : rien ici ne falsifie une empreinte de navigateur, rien
n'achète la résolution d'un captcha. Un clic, une fois, et le profil s'en souvient
— y compris après un redémarrage.

Ce n'est pas facultatif, et il vaut la peine de savoir pourquoi. Mesuré sur un
profil neuf : le site affiche ses pages sans broncher, mais refuse les appels de
données par un 403 portant un marqueur anti-robot, et au bout de quelques requêtes
il finit par contrôler la page elle-même. Un profil tout neuf n'a simplement aucune
validation. Savoir si un compte apporte quelque chose en plus n'a pas été mesuré,
donc ce document ne l'affirme pas.

### Avec Docker, sur un serveur, un NAS, une machine partagée

```bash
docker compose up -d
```

Puis on branche son client dessus : voir [brancher un
client](#brancher-un-client), pour Claude Code, Claude, ChatGPT et Codex.

Rien à compiler et aucun JDK à installer : l'image est construite et publiée par
l'intégration continue.

La première fois, lancez plutôt `docker compose up` sans `-d` : le conteneur
affiche un message d'accueil avec les deux adresses et l'état du profil. Ensuite,
`docker compose logs lbc` le redonne à tout moment. Docker n'affiche rien de
l'intérieur d'un conteneur démarré en arrière-plan, c'est une limite de Docker et
non un oubli.

Le clic de tout à l'heure se fait ici à travers une page : ouvrez
<http://localhost:7900>, vous y regardez le navigateur du conteneur, et vous passez
le contrôle dedans.

## L'installation sur le poste, en détail

Ce que l'[installation](#sur-votre-ordinateur-windows-ou-mac) plus haut ne dit pas,
parce qu'elle n'a pas besoin de le dire pour fonctionner.

**Il existe aussi des versions à décompresser**, pour qui préfère ne rien
installer : `…-windows-x64-portable.zip` contient `le-bon-container.exe`, et les
`…-macos-*.zip` contiennent la même `.app` que les images disque. Rien n'est écrit
ailleurs que dans votre dossier de données.

**macOS refuse un numéro de version qui commence par zéro.** L'application affiche
donc un numéro de plus que le projet — `1.1.x` pour un projet en `0.1.x` — et c'est
le nom du fichier qui porte la vraie version.

**Aucun Java à installer** : un runtime taillé aux modules de l'application est
inclus dans chaque fichier. Mesuré au moment de la construction, côté Windows :
100 Mo pour le msi, 99 Mo pour le zip, dont 50 Mo de runtime Java et 33 Mo pour le
Node que Playwright transporte. Les images macOS sont du même ordre, 106 Mo pour
l'Apple Silicon et 109 Mo pour l'Intel. Environ 120 Mo sur le disque après
installation, contre 2,2 Go pour l'image Docker, parce que le navigateur et l'écran
sont déjà là.

**Les mises à jour suivent le même rythme que l'image.** Deux canaux, construits et
publiés par l'intégration continue :

| | Image Docker | Windows et Mac |
|---|---|---|
| À chaque changement sur `main` | `ghcr.io/pharaphara/lbc:latest` | la pré-version [`edge`](https://github.com/pharaphara/le-bon-container/releases/tag/edge) |
| À chaque version publiée | `ghcr.io/pharaphara/lbc:0.1.0` | la release numérotée |

Les adresses de l'`edge` ne changent jamais, et servent toujours la dernière
construction. Ce sont celles des liens plus haut :

```
…/releases/download/edge/le-bon-container-edge-windows-x64.msi
…/releases/download/edge/le-bon-container-edge-windows-x64-portable.zip
…/releases/download/edge/le-bon-container-edge-macos-arm64.dmg
…/releases/download/edge/le-bon-container-edge-macos-x64.dmg
```

Chaque construction `edge` porte un numéro de version plus élevé que la précédente,
et c'est volontaire : Windows décide d'installer ou de ne rien faire en comparant
les versions, donc deux installeurs qui s'appellent tous les deux `0.1.0` sont pour
lui le même produit déjà installé. Avec un numéro qui monte, l'installeur
s'installe par-dessus le précédent sans rien désinstaller.

En revanche **rien ne se met à jour tout seul sur votre machine** : c'est un
installeur à relancer, ou un dossier à remplacer. Le profil et les recherches
vivent ailleurs, donc une réinstallation ne touche ni votre session ni vos données.

**Sur la méfiance des deux systèmes**, dont les gestes sont donnés plus haut : un
certificat de signature Windows coûte quelques centaines d'euros par an, et la
notarisation Apple demande un compte développeur. Ce projet n'a ni l'un ni l'autre,
et le dire est plus honnête que de faire comme si l'avertissement n'existait pas.
En ligne de commande sur Mac, `xattr -dr com.apple.quarantine
/Applications/le-bon-container.app` fait la même chose que le bouton des réglages.

Ce que l'installation sur le poste change par rapport au conteneur, et c'est plutôt
à son avantage :

| | Conteneur | Installation sur le poste |
|---|---|---|
| Navigateur | un Chromium téléchargé, profil neuf | votre Chrome ou Edge déjà installé |
| Voir la page | <http://localhost:7900>, un visualiseur | la fenêtre est sur votre bureau |
| Profil et données | des volumes Docker | `%LOCALAPPDATA%\le-bon-container\` ou `~/Library/Application Support/le-bon-container/` |
| Branchement | HTTP sur `localhost:8788` | HTTP, ou l'entrée standard et le client lance tout |
| À installer d'abord | Docker | rien |

Le navigateur s'ouvre sur un **profil à part**, pas celui de votre navigation
quotidienne : Chrome refuse d'ouvrir un port de débogage sur un profil déjà ouvert,
et mélanger les deux serait de toute façon désagréable.

Pour arrêter : fermez la fenêtre de console sous Windows, quittez l'application sur
Mac, ou fermez l'assistant si c'est lui qui l'a lancée. Le navigateur se ferme avec,
et proprement, donc pas de bandeau « restaurer la session » au démarrage suivant.

Pour construire soi-même, avec un JDK 21 :

```powershell
mvn -B -DskipTests package
pwsh package/windows/package.ps1          # -Type msi ou -Type portable
```

```bash
mvn -B -DskipTests package
./package/macos/package.sh                # --type dmg ou --type portable
```

Le msi demande [WiX 3](https://github.com/wixtoolset/wix3/releases) ; sans lui, le
script le dit et produit quand même le zip. Chaque script construit pour la machine
sur laquelle il tourne : jpackage ne sait pas faire autrement.

## Brancher un client

Deux façons d'être branché, et elles ne servent pas la même chose.

**En HTTP**, sur `http://localhost:8788/mcp` : un serveur qui tourne, que plusieurs
clients peuvent partager, et dont le navigateur et le profil restent chauds entre
deux conversations. C'est ce que fait le conteneur, et c'est le seul mode qui
convienne à un ChatGPT ou à une machine distante.

**Sur l'entrée standard**, avec `--stdio` : c'est le client qui lance le programme,
donc il n'y a rien à démarrer d'avance et rien qui traîne derrière. Sur un poste
avec l'installeur Windows ou Mac, c'est généralement ce qu'on veut.

### En HTTP

Le serveur écoute sur `http://localhost:8788/mcp`. Voici les quatre cas les plus
courants.

**Claude Code**

```bash
claude mcp add --transport http lbc http://localhost:8788/mcp
```

**Claude, application de bureau**

Dans le fichier de configuration des serveurs MCP :

```json
{ "mcpServers": { "lbc": { "type": "http", "url": "http://localhost:8788/mcp" } } }
```

Les versions récentes permettent aussi d'ajouter un connecteur personnalisé
depuis les réglages, en collant la même adresse.

**ChatGPT**

Il faut une adresse **publique en HTTPS** : ChatGPT n'atteindra jamais votre
`localhost`. Mettez donc un reverse proxy avec TLS devant le port 8788, par
exemple `lbc.exemple.org`, puis ajoutez-le comme connecteur personnalisé dans les
réglages de votre compte. La disponibilité de cette fonction dépend de votre offre
et de vos réglages, ce document ne peut pas le savoir à votre place. Et n'exposez
rien sans authentification devant : ces outils pilotent un navigateur qui porte
votre session.

**Codex**

Dans `~/.codex/config.toml` :

```toml
[mcp_servers.lbc]
command = "npx"
args = ["-y", "mcp-remote", "http://localhost:8788/mcp"]
```

Cette forme passe par une passerelle, donc elle marche quelle que soit la version.
Si la vôtre accepte directement une adresse HTTP, la déclarer ainsi évite la
passerelle.

**N'importe quel autre client qui ne parle que stdio** se branche de la même
façon, par une passerelle du type `mcp-remote` pointée sur la même adresse — ou,
avec l'installation sur le poste, sans passerelle du tout : voir juste en dessous.

### Sur l'entrée standard

Le chemin du programme, suivi de `--stdio`. Rien à lancer d'avance : le client
démarre le serveur quand il en a besoin, et l'arrête en même temps que lui. C'est
ce que fait l'installation sur le poste, et la configuration pour Claude en
application de bureau est donnée [tout en
haut](#sur-votre-ordinateur-windows-ou-mac).

**Claude Code** :

```bash
claude mcp add lbc -- /Applications/le-bon-container.app/Contents/MacOS/le-bon-container --stdio
```

**Codex**, dans `~/.codex/config.toml` :

```toml
[mcp_servers.lbc]
command = "/Applications/le-bon-container.app/Contents/MacOS/le-bon-container"
args = ["--stdio"]
```

Dans ce mode, la sortie standard appartient au protocole : une ligne de journal
qui atterrirait là ne serait pas du bruit, mais une erreur d'analyse à l'autre
bout. Les journaux vont donc dans un fichier, et le message d'accueil sur la
sortie d'erreur, que les clients savent afficher :

```
%LOCALAPPDATA%\le-bon-container\lbc.log
~/Library/Application Support/le-bon-container/lbc.log
```

Le navigateur s'ouvre quand le client démarre le serveur, et se ferme avec lui. Si
vous lancez deux clients, le second se rattache au navigateur du premier plutôt
que d'en ouvrir un deuxième.

## Les outils

Quatorze, rangés par ce qu'on en fait. La colonne de droite dit ce que l'appel coûte
au site, parce que c'est ce qui décide si l'on peut le répéter sans y penser.

**Chercher et comparer**

| Outil | Ce qu'il fait | Ce que ça demande au site |
|---|---|---|
| `search` | Collecte une recherche. Rend les repères de marché, puis un tableau. | Un rendu de page, puis un appel par centaine d'annonces. |
| `results` | Relit ce qui a été collecté : filtrer, trier, paginer. | Rien. |
| `ad` | Tout sur une annonce. `refresh=true` retourne voir si le prix a bougé. | Rien, ou un rendu avec `refresh`. |
| `stats` | Le marché en chiffres, éventuellement par marque, année, ville ou vendeur. | Rien. |
| `filters` | Ce que le site a retenu d'une adresse de recherche, et ce qu'il a jeté en silence. | Un rendu. |
| `categories` | Les 45 catégories mesurées, ou le sondage d'un identifiant. | Rien, ou un rendu par sondage. |

**Lire ses messages**

| Outil | Ce qu'il fait | Ce que ça demande au site |
|---|---|---|
| `threads` | Les conversations de la boîte : avec qui, sur quelle annonce, depuis quand. | Un rendu, ou rien avec `offline`. |
| `thread` | Une conversation, tous ses messages, chacun étiqueté par son auteur. | Un rendu, ou rien avec `offline`. |

**Écrire**

| Outil | Ce qu'il fait | Ce que ça demande au site |
|---|---|---|
| `reply` | **Un** message dans une conversation qui existe. Un clic, aucune reprise. | Un rendu, l'envoi, une relecture. |
| `contact` | Ouvre **une** conversation sur une annonce. Le seul outil plafonné. | Un rendu, l'envoi, une relecture. |
| `sent` | Tout ce qui est parti d'ici, texte intégral, échecs compris. | Rien. |

**Tenir la maison**

| Outil | Ce qu'il fait | Ce que ça demande au site |
|---|---|---|
| `searches` | Les recherches sur le disque, et celle que les autres outils visent par défaut. | Rien. |
| `forget` | Supprime une recherche et ses annonces. Les conversations ne sont jamais touchées. | Rien. |
| `status` | Comment tout est câblé, et où cliquer si un mur apparaît. | Rien. |

`reply` et `contact` acceptent `dry=true` : toutes les vérifications sont faites, la
zone de saisie et le bouton sont trouvés et nommés, et rien n'est envoyé.

## Comment ça marche

Quatre choses ont été mesurées plutôt que supposées, et elles font toute la
conception.

**La page livre sa propre charge de recherche.** Une page de résultats embarque la
requête exacte que le site a dérivée de l'URL. Donc rien n'est inventé : on
construit une URL avec des paramètres mesurés un par un contre le total que le site
annonce, on la rend une fois, puis on rejoue sa propre charge pour parcourir le
reste. Le rendu est le poste coûteux, et il n'a lieu qu'une fois.

**La pagination se fait sur `offset` seul.** Le `pivot` que le site renvoie
ressemble à un curseur mais n'est qu'une liste d'identifiants déjà montrés : le
rejouer depuis l'offset zéro rend les mêmes annonces. `max_pages` vaut 2 pour 122
annonces, donc il est affiché et jamais utilisé comme borne.

**La liste porte déjà tout.** Mesuré sur une annonce : 6588 caractères de
description dans les résultats de recherche, exactement autant que sur sa propre
page, avec tous les attributs et toutes les photos. Donc `ad` ne coûte rien et ne
touche pas au réseau. Visiter une annonce n'apprend qu'une seule chose que la liste
ignore : si le prix a bougé ou si elle est vendue depuis.

**L'API se répète.** Trois réponses totalisant 224 lignes ne portaient que 120
identifiants distincts. Le dédoublonnage n'est pas une précaution ici, c'est une
obligation, et le nombre affiché est toujours celui des annonces uniques.

**Et quand les appels de données sont refusés, les pages rendues marchent
encore.** Tant qu'un profil n'a pas de validation, on lit ce que la page rend
elle-même, une trentaine d'annonces à la fois, et on pagine par l'URL. C'est plus
lent, un rendu par page, et la réponse le dit en toutes lettres au lieu de faire
semblant. Passez le contrôle une fois et la voie rapide s'ouvre d'elle-même.

**Et la messagerie n'appelle rien que la page n'ait appelé.** Mesuré : la page de
messagerie ne porte aucune conversation. Elle est dessinée par le navigateur, qui va
chercher la liste une fois la page ouverte, puis les messages de la conversation
affichée. L'outil ouvre donc la page comme une personne, et lit **les réponses que la
page a reçues pour elle-même**. Il n'émet aucune requête de son côté et ne garde
aucune adresse à appeler : laquelle de ces réponses est la boîte se décide à sa
**forme**, jamais à sa provenance, si bien que le jour où le site déplace ses appels,
rien ne s'en aperçoit ici. Un blob de résultats pèse près d'un mégaoctet, donc les
annonces sont reconnues dans la page ; une boîte de messages tient dans quelques
dizaines de conversations, donc la reconnaissance se fait en Java, où un échantillon
figé peut la fixer. C'est ce seul déplacement qui rend « on ne devine pas » et « tout
est testable hors ligne » la même phrase.

Et une dernière chose, qui ne tient pas au site : **les numéros ne bougent
jamais.** Une annonce garde le numéro reçu la première fois qu'on l'a vue.
`ad(number=7)` désigne la même annonce dix messages plus tard, après deux pages de
plus et un tri par prix. Une conversation et un message aussi, et pour une raison de
plus : une boîte est listée du plus récent au plus ancien, donc une position veut dire
autre chose chaque fois que quelqu'un vous écrit. Cette seule propriété rend
supportable une longue conversation avec une place de marché.

## Les catégories sont mesurées, pas recopiées

Quarante-cinq, et chaque identifiant vient des données du site plutôt que des notes
de quelqu'un. Chaque annonce porte à la fois son `category_id` et son
`category_name`, donc parcourir le site trié par date rend des paires canoniques à
la douzaine : 210 annonces sur six pages en ont donné 44 d'un coup.

Cette méthode a immédiatement corrigé deux identifiants qui avaient l'air justes et
ne l'étaient pas. Les jouets, c'est 41, alors que 40 est Collection. Le jardin,
c'est 52, alors que 32 est l'équipement industriel. L'un comme l'autre auraient
rendu un marché vide sans la moindre erreur, et c'est bien le défaut qui compte
ici : un mauvais identifiant n'échoue pas, il ne trouve simplement rien.

Un nom jamais mesuré est donc refusé plutôt qu'utilisé. N'importe quel identifiant
numérique fonctionne directement, et `categories(verify=["70"])` en sonde un sur le
champ et vous dit comment le site l'appelle.

## Aucun déguisement, jamais

Le mur sur ce genre de site est un défi JavaScript, pas une empreinte. Six sessions
sur quatre familles d'empreintes maquillées ont toutes été refusées, là où un vrai
navigateur avec une vraie session est passé sans encombre. Mieux se déguiser est
donc la mauvaise dimension.

Alors ce conteneur pilote un vrai navigateur avec votre propre session. Il ne
bricole pas `navigator`, il ne falsifie pas d'agent utilisateur, il ne passe même
pas le drapeau qui masque l'automatisation, et il n'appelle jamais de service de
résolution de captcha. Devant un contrôle il attend, parce qu'un vrai navigateur en
vient souvent à bout tout seul, puis il coche au plus une case. Un puzzle est
l'endroit où il s'arrête et vous renvoie vers <http://localhost:7900>. Un test
impose tout cela : quinze motifs sont bannis du dépôt, et le détecteur est
lui-même éprouvé contre un déguisement connu.

## Comment le navigateur est démarré, et pourquoi ça compte plus que tout

C'est la découverte la plus utile du projet, et elle a été mesurée en comparant ce
conteneur à un navigateur qui lit ce genre de site tous les jours depuis des mois
sans jamais se faire restreindre.

| Vu depuis une page | Navigateur démarré par la bibliothèque | Navigateur démarré normalement |
|---|---|---|
| `navigator.webdriver` | `true` | `false` |
| `navigator.plugins` | 0 | 5 |

Laisser Playwright lancer le navigateur ajoute le drapeau d'automatisation, et la
page le voit. Démarrer un navigateur de bureau ordinaire avec un port de débogage
ouvert, puis simplement s'y rattacher, ne l'ajoute pas. C'était la seule différence
structurelle entre les deux installations.

C'est pourquoi l'application démarre elle-même un navigateur ordinaire, avec un
port de débogage ouvert, et s'y rattache. C'est ce que fait `LBC_BROWSER: attach`.
Rien n'est falsifié et rien n'est masqué : un drapeau n'est simplement pas ajouté.
On ne bricole pas `navigator`, on ne passe pas le fameux drapeau qui masque
l'automatisation, et la différence tient uniquement à la façon de lancer le
programme.

Lequel elle démarre dépend de la machine, et l'ordre n'est pas innocent : votre
Chrome, votre Edge ou votre Chromium d'abord, le Chromium de Playwright en dernier.
Un navigateur que quelqu'un a installé et avec lequel il lit le web porte un
profil, un historique et une réputation ; la copie téléchargée par une
bibliothèque de test ne porte rien de tout cela, et les sites qui distribuent des
murs savent faire la différence. Dans le conteneur ce dernier est le seul présent,
et c'est une raison de plus de préférer l'installation Windows si vous avez le
choix.

Si un navigateur écoute déjà sur le port 9222, c'est celui-là qui est utilisé, sans
rien démarrer : le vôtre, avec votre session, vaut toujours mieux que le nôtre.

`LBC_BROWSER: launch` rend l'ancien comportement, où la bibliothèque lance le
navigateur elle-même : plus simple, et plus bruyant. `LBC_BROWSER: off` ne démarre
rien du tout.

## Rien en silence

Chaque réduction est comptée et montrée, sur une ligne commençant par `!!`. Un
critère que le site a ignoré, une annonce écartée parce qu'elle venait d'une autre
rubrique, un doublon, une collecte arrêtée avant la fin, une recherche servie
depuis le disque : chacune produit un chiffre dans la réponse.

C'est le défaut contre lequel ce projet est bâti. Un tableau qui a perdu un tiers de
ses lignes sans le dire se lit exactement comme un marché étroit, et un assistant
n'a aucun moyen de faire la différence.

## La messagerie, et ce qu'elle refuse de faire

Un assistant peut lire ses conversations et répondre dedans, assez bien pour mener
seul une négociation sur un objet. C'est la partie du projet qui écrit à de vraies
personnes, donc c'est la seule qui soit construite à partir d'échecs plutôt qu'à
partir d'une idée.

**Profondeur, pas largeur.** Beaucoup d'échanges dans une même conversation, c'est
une négociation. Beaucoup de conversations ouvertes avec des inconnus, c'est du
spam, et aucun réglage de ce conteneur n'en fera autre chose. Le plafond est donc
sur les conversations **ouvertes** et jamais sur les réponses : trois par jour, et
jamais deux fois la même annonce. Un second message sur une annonce déjà contactée
est une réponse. Le compteur est un fichier qui ne fait que grandir, donc redémarrer
ne rend pas un essai gratuit, et il compte les **tentatives** et non les
confirmations : un message qui a peut-être atteint quelqu'un compte comme un message
parti.

**Trois niveaux, et celui qui est livré envoie.**

| niveau | `threads` `thread` `sent` | `reply` | `contact` |
|---|---|---|---|
| `read` | oui | non | non |
| `reply` | oui | oui | non |
| `full` (**livré**) | oui | oui | oui, dans la limite du plafond |

C'est un choix, pas un oubli : un outil fait pour négocier et livré muet ne négocie
pas. `read` est là pour qui veut l'inverse. Aucun niveau n'achète, ne paie ni ne
touche un bouton d'achat, parce qu'aucun code ici ne le fait. Et techniquement, le
niveau n'est pas un `if` qu'on peut oublier : la méthode qui tape dans la page exige
une permission que seul le portillon fabrique, un test vérifie qu'il n'existe qu'un
seul endroit où du texte est tapé, et au niveau `read` le navigateur n'est pas même
démarré.

**Un envoi n'est un envoi qu'une fois recompté.** Trois choses ont été mesurées sur
une vraie négociation, en septembre 2026, et chacune a coûté quelque chose.

Un second processus qui se rattache au même navigateur expire au bout de vingt
secondes, puis de quatre-vingt-dix. Il n'y a donc pas de second processus : l'envoi
passe par la session déjà ouverte, comme un geste humain.

Un clic visé par **position** est tombé à côté du bouton, parce que la zone de
saisie grandit avec un texte long et pousse la page vers le bas. Le message était
parfaitement tapé et rien n'est parti. Le bouton est donc trouvé par son **nom
accessible**, et un test interdit au dépôt les verbes qui permettraient de revenir à
une position.

D'où la suite : après le clic, la conversation est relue et les messages sont
recomptés. `reply` réclame pour cela le compte que `thread` vient de vous donner, et
refuse si ce compte a bougé. Ce n'est pas une politesse, c'est ce qui rend « toujours
relire avant de réessayer » **arithmétique** : si un envoi précédent est réellement
parti, le compte a bougé, et la reprise est refusée par une soustraction.

Les issues portent chacune un nom. `not_sent`, rien n'est parti. `duplicate`, c'est
parti deux fois, et c'est la panne coûteuse : l'interlocuteur lit de l'empressement,
et ça ne se rattrape pas. `unconfirmed`, on ne sait pas. Tout ce qui n'est pas clair
se résout vers « c'est peut-être parti » et jamais vers « réessaie », parce que l'une
de ces deux erreurs se paie devant une vraie personne et l'autre coûte un coup d'œil.

**Le registre ne se réécrit pas.** Chaque tentative laisse deux lignes sous un même
identifiant : une avant que quoi que ce soit soit tapé, une après la relecture. Une
tentative sans ligne d'issue est donc le procès-verbal honnête de « ça a cliqué et on
n'a jamais su », ce qui est exactement ce qu'on veut trouver après un plantage. Le
texte intégral y est, jamais tronqué : les mots exacts sont tout le levier d'une
négociation, et un relevé raccourci de ce qu'on a dit à un inconnu n'est pas un
relevé.

**Et une boîte illisible n'est pas une boîte vide.** `threads` rend trois réponses
distinctes : des conversations reconnues, une boîte reconnue et vide, ou une page
que personne n'a su lire, celle-là avec les clés que la page exposait. Vu de
l'extérieur, une boîte vide et une page illisible se ressemblent exactement et
veulent dire le contraire ; les confondre serait la pire erreur que cet outil puisse
commettre, parce que tous les chiffres qui suivent seraient faux sans en avoir l'air.
Un test l'interdit nommément.

**Un message que personne n'a écrit n'est pas à eux.** Mesuré aussi : une
conversation porte des messages que le site envoie de lui-même, « votre offre a bien
été envoyée », « votre paiement est validé », et ils arrivent marqués exactement
comme ce que dit l'autre personne. L'outil les étiquette `site`, à part de `them` et
de `YOU`. Sans cela, un assistant pourrait citer à un vendeur une notification de la
plateforme comme si c'étaient ses propres mots, ce qui est précisément le fait faux
qu'on lui demande de ne jamais énoncer.

**Ce qui a été mesuré sur le vrai site, et ce qui ne l'a pas été.** Le 5 décembre
2026, sur une session connectée : la boîte, deux conversations vérifiées message par
message contre un journal tenu à la main (treize messages au journal, quatorze lus :
les treize dans l'ordre et avec les bons auteurs, plus une réponse arrivée après la
fin du journal et que personne n'avait vue), et **un envoi réel**, vers le
propre compte de la personne qui faisait la mesure, confirmé par recomptage : six
messages avant, sept après, un seul exemplaire. Les trois gardes qui refusent avant
de taper ont été éprouvées sur le site, sans rien envoyer.

Cette passe a contredit quatre choses que le code supposait, et chacune aurait donné
une réponse fausse plutôt qu'une erreur. La boîte n'était pas à l'adresse supposée.
Ses conversations n'étaient pas dans la page. Le premier champ d'une page de
conversation est la barre de recherche du site, pas la zone de saisie : « le premier
champ où l'on peut taper » aurait tapé un message dans une recherche d'annonces. Et
après le premier envoi, la conversation sur le disque comptait un message de plus que
la vraie. Chacune a maintenant son test.

Ce qui **n'est pas** mesuré : le formulaire qui s'ouvre derrière le bouton
« Contacter » d'une annonce. La page de l'annonce et le nom du bouton le sont, sans
cliquer ; ouvrir ce formulaire sur l'annonce d'un inconnu sortait de ce que la
personne avait accepté. `contact` va donc jusqu'au bouton avec certitude, et pour la
suite il ne tape rien s'il ne trouve pas le champ et le bouton attendus, en disant ce
qu'il a trouvé. `contact(dry=true)` s'arrête au bouton et ne clique sur rien.

Le jour où le site change de forme, `threads(debug=true)` et `thread(debug=true)`
écrivent sur le disque ce que la page portait et ce qu'elle a reçu : c'est
l'instrument avec lequel tout ceci a été mesuré.

## Ce qu'il faut pour le faire tourner

Mesuré, pas estimé, sur une machine à six cœurs.

| | Mesure |
|---|---|
| Image | 2,2 Go |
| RAM au repos | 467 Mio, navigateur allumé compris |
| RAM pendant une recherche | 960 Mio au plus haut |
| CPU au repos | 0,5 % |
| Données | environ 8 Ko par annonce, soit 8 Mo pour mille |

L'installation Windows demande bien moins de disque, parce que tout ce qu'elle ne
transporte pas est déjà sur la machine : le navigateur et l'écran.

| | Mesure |
|---|---|
| Installeur msi | 100 Mo |
| Zip portable | 99 Mo |
| Dont runtime Java | 50 Mo, taillé aux modules chargés, contre 286 Mo pour un JDK entier |
| Sur le disque | environ 120 Mo |

La mémoire n'a pas été mesurée sur Windows, et ce document ne l'inventera pas :
c'est le même navigateur et la même machine Java, sans le serveur d'affichage ni
le visualiseur.

En pratique : **1,5 Go de RAM pour le conteneur, 3 Go de disque, deux cœurs**, et
pas de carte graphique. Si la machine est déjà chargée, `LBC_BROWSER: launch` ne
garde pas de navigateur allumé entre deux appels, au prix d'un démarrage à chaque
session et d'un navigateur qui annonce être piloté.

Un conteneur qui embarque un vrai navigateur ne peut pas être petit, et voici où
vont les 2,2 Go : 780 Mo pour Chromium et ses bibliothèques, 520 Mo pour le
serveur d'affichage et le visualiseur, 250 Mo pour la machine Java, le reste pour
l'application. La première piste pour alléger est une variante sans visualiseur,
pour qui se rattache à son propre navigateur : elle enlève 520 Mo d'un coup.

## Configuration

Tout a une valeur par défaut qui fonctionne. On ne règle que ce dont on a besoin.

**Dans le conteneur**, dans `compose.yaml`, en variables d'environnement.

**Sur un poste Windows ou Mac**, dans un fichier, parce qu'une variable
d'environnement est la bonne façon de régler un conteneur et une mauvaise façon de
régler une application qu'on lance au double-clic. En poser une pour une `.app`
ouverte depuis le Finder est franchement pénible. Le fichier s'appelle
`settings.yaml` et il est à côté du profil et des recherches, là où cette
application range déjà ce qui lui appartient :

| | Où mettre `settings.yaml` |
|---|---|
| Windows | `%LOCALAPPDATA%\le-bon-container\settings.yaml` |
| macOS | `~/Library/Application Support/le-bon-container/settings.yaml` |
| Linux | `~/.local/share/le-bon-container/settings.yaml` |

Il n'existe pas au départ, et son absence ne gêne rien. Les noms sont ceux du
tableau ci-dessous sans le préfixe, en minuscules et avec des tirets :

```yaml
lbc:
  autonomy: read          # une boîte en lecture seule
  talk:
    threads-per-day: 1
  pace:
    call-min-ms: 3000
```

Et une variable d'environnement l'emporte toujours sur le fichier, **réglage par
réglage** : le fichier sert à ce qu'on veut à chaque fois, la variable à la fois où
l'on veut autre chose. Régler `autonomy` dans le fichier et lancer une fois avec
`LBC_AUTONOMY=full` fait exactement ce qu'on espère, et les autres valeurs du
fichier restent en place.

| Variable | Défaut | Ce que c'est |
|---|---|---|
| `LBC_DATA` | `/data`, sinon `%LOCALAPPDATA%\le-bon-container\data` | Un dossier par recherche. À monter pour conserver ses recherches. |
| `LBC_PROFILE` | `/profile`, sinon `…\le-bon-container\profile` | Le profil du navigateur, pour qu'une connexion survive à un redémarrage. |
| `LBC_BROWSER` | `attach` | `attach` démarre un navigateur ordinaire et s'y rattache, `launch` laisse la bibliothèque le lancer, `off` ne démarre rien. |
| `LBC_HEADLESS` | `false` | Un humain doit pouvoir voir la page pour passer un contrôle. |
| `LBC_CDP_URL` | vide | Se rattacher à un navigateur déjà lancé au lieu d'en démarrer un. |
| `LBC_VNC_URL` | l'adresse du visualiseur dans l'image, vide ailleurs | Où envoyer un humain quand un mur demande un clic. Vide, les messages parlent de la fenêtre du bureau. |
| `LBC_VNC_PASSWORD` | vide | À renseigner avant d'exposer le port 7900 ailleurs que sur la machine locale. |
| `LBC_VIEWER` | `on` | `off` supprime l'affichage et le visualiseur. Sans objet hors conteneur. |
| `LBC_PACE_CALL_MIN_MS` | `1500` | Pause la plus courte entre deux appels de données. |
| `LBC_PACE_CALL_MAX_MS` | `3500` | La plus longue, tirée au hasard entre les deux. |
| `LBC_PACE_RENDER_MIN_MS` | `6000` | Entre deux rendus de page, qui coûtent bien plus cher au site. |
| `LBC_PACE_RENDER_MAX_MS` | `10000` | Idem, borne haute. |
| `LBC_PACE_CALLS_PER_MINUTE` | `20` | Plafond, quoi que disent les pauses. |
| `LBC_PACE_PAGES_MAX` | `20` | Butée dure sur le nombre de pages par collecte. |
| `LBC_PACE_RENDERED_PAGES_MAX` | `3` | Pages par appel sur la voie lente. |
| `LBC_MAX_ADS` | `2000` | Butée dure sur le nombre d'annonces par recherche. |
| `LBC_AUTONOMY` | `full` | Ce que la messagerie peut faire : `read`, `reply` ou `full`. La valeur livrée envoie. |
| `LBC_TALK_THREADS_PER_DAY` | `3` | Conversations **ouvertes** par jour. Jamais un plafond sur les réponses. |
| `LBC_TALK_CONFIRM_WAIT_MS` | `15000` | Combien de temps relire une conversation avant de déclarer un envoi non confirmé. |
| `LBC_TALK_QUIET_MINUTES` | `60` | En dessous, répondre est signalé et non refusé. |
| `LBC_TALK_SEND_BUTTON_NAMES` | `Envoyer mon message,…` | Les noms acceptés pour le bouton d'envoi. Le premier est mesuré. |
| `LBC_TALK_COMPOSER_NAMES` | `Ecrire mon message,…` | Les noms acceptés pour la zone de saisie. Le premier est mesuré, écrit comme le site l'écrit. |
| `SERVER_PORT` | `8788` | Le port d'écoute de MCP, en HTTP. |

Et un seul argument en ligne de commande, `--stdio`, qui remplace le serveur HTTP
par un dialogue sur l'entrée standard : voir [brancher un
client](#sur-lentrée-standard).

**Apportez votre navigateur.** Avec `LBC_CDP_URL` pointant sur un Chromium déjà
lancé avec le pilotage à distance activé, le conteneur s'y rattache et utilise son
premier contexte, c'est-à-dire le vrai profil avec la vraie session. Rien n'est
lancé et rien n'est fermé : le navigateur est le vôtre.

**Derrière un reverse proxy.** Le port 7900 est une page web, donc n'importe quel
reverse proxy peut la mettre derrière un nom à vous, par exemple
`lbc.exemple.org`. Renseignez `LBC_VNC_PASSWORD` d'abord : qui ouvre cette page
pilote un navigateur qui porte votre session, et c'est exactement pour cela que le
fichier compose lie les deux ports à la machine locale tant que vous n'en décidez
pas autrement.

**Derrière un VPN.** Rien à coder : Docker sait déjà le faire avec
`network_mode: "service:<vpn>"`, en déplaçant la publication des ports sur le
conteneur VPN. Mais réfléchissez avant, parce que c'est souvent contre-productif
ici. Une sortie de VPN commercial est une adresse de centre de données, et la
réputation de l'adresse est précisément ce que les contrôles anti-robot notent :
le mur apparaîtra plus souvent, pas moins. Le cas qui a du sens est l'inverse, un
VPN vers votre propre réseau, qui garde une adresse résidentielle et permet de
faire tourner le conteneur ailleurs tout en sortant de chez vous.

**Où vivent vos données.** Un dossier par recherche sous `/data` :

```
/data/<recherche>/
  search.json    l'url, la charge que le site en a dérivée, les totaux, où la pagination s'est arrêtée
  ads.jsonl      une ligne par annonce, l'objet du site lui-même, numéroté
  skipped.jsonl  les annonces écartées, avec le motif, pour vérifier que le filet était juste
  seen.tsv       le registre identifiant vers numéro, et c'est pourquoi les numéros ne bougent pas
  ads/<id>.json  ce qu'une revérification a ramené
```

C'est l'objet brut qui est stocké, pas une vue compacte. La description complète y
est de toute façon, et recalculer la vue à la lecture évite des colonnes périmées le
jour où la formule change.

Les conversations vivent à côté, dans `/data/.talk`, et pas dans une recherche : une
conversation survit à la recherche qui a trouvé l'annonce, et oublier une recherche ne
doit pas l'emporter avec elle.

```
/data/.talk/
  opened.tsv      date, heure, annonce, conversation. En ajout seul, et c'EST le compteur du jour.
  sent.jsonl      toute tentative, confirmée ou non, texte intégral. En ajout seul.
  convos.tsv      le registre numéro vers conversation, et c'est pourquoi les numéros ne bougent pas
  last-inbox.json   seulement sur threads(debug=true) : ce que la page portait et ce qu'elle a reçu
  last-thread.json  idem pour thread(debug=true)
  <conversation>/
    thread.json     l'annonce, l'interlocuteur, l'adresse, l'état de la dernière lecture
    messages.jsonl  une ligne par message jamais vu, numérotée, avec qui l'a écrit. En ajout seul.
    seen.tsv        clé de message vers numéro
    live.txt        les messages que le site tenait à sa dernière lecture complète
```

Ce qui est affiché et compté, c'est la conversation telle que le site l'a donnée en
entier la dernière fois, pas tout ce qui est jamais passé par ici. Le compte est ce
contre quoi une réponse est vérifiée, donc il doit être celui du site : un message
écrit deux fois sur le disque ne doit pas faire paraître la conversation plus longue
qu'elle n'est. Rien n'est jeté pour autant, et un numéro n'est jamais réattribué.

Le compteur du jour n'est jamais stocké comme un nombre : il est compté à la lecture
des lignes d'un fichier qui ne fait que grandir. Un compte dérivé ne peut pas dériver,
ne peut pas être compté deux fois par un plantage entre deux écritures, et survit à un
redémarrage gratuitement. Exactement le raisonnement qui fait que `seen.tsv` **est** la
numérotation au lieu d'en être un cache.

**La cadence se règle dans le compose.** Ce sont les nombres qui décident si le
site vous voit comme un visiteur ou comme une nuisance. Les valeurs par défaut
viennent d'un navigateur qui lit ce genre de site tous les jours depuis des mois :
une à trois secondes entre deux appels, six à dix entre deux rendus de page. Aller
plus vite ne collecte pas plus, ça collecte moins longtemps.

## Si l'accès est temporairement restreint

Ça arrive, et c'est mesuré : un profil sans validation qui insiste finit par voir
« accès temporairement restreint ». Ce n'est pas un contrôle à passer, c'est une
pause à prendre. Cliquer n'y changera rien, et réessayer aggrave les choses.

L'outil le reconnaît et le dit autrement qu'un simple mur : il vous demande de vous
arrêter, pas d'aller cliquer. Deux choses à garder en tête. Votre adresse est
probablement partagée avec vos autres outils, donc insister depuis ce conteneur
dégrade ce qui marche ailleurs. Et la sortie, ce n'est pas un contournement : c'est
un profil avec une vraie session et une cadence plus lente.

## Développement

```bash
mvn verify              # la logique métier : sans navigateur, sans réseau, sur échantillons figés
mvn spring-boot:run     # le lancer sur sa machine
docker build -t lbc .   # l'image
```

```powershell
pwsh package/windows/package.ps1   # le msi et le zip, sur Windows, après un mvn package
```

Lancé à la main, le serveur prend le navigateur de la machine et écrit sous votre
dossier de données : pas besoin de conteneur pour le développement courant.

L'intégration continue ne fait pas que construire : elle installe le msi, monte
l'image disque, démarre le conteneur, et interroge les trois applications ainsi
installées — le navigateur annonce-t-il être piloté, la sortie standard ne porte-t-elle
que du protocole, un navigateur survit-il au serveur. Chaque machine dépose au
passage une capture de ce qu'elle avait à l'écran, jointe au build.

Playwright embarque son propre Node pour cinq plateformes, et c'est ainsi qu'il
garantit la version dont il a besoin. L'image garde celle qu'elle exécute et jette
les quatre autres, soit 155 Mo ; l'installation Windows fait le même tri et passe
de 204 Mo à 35 Mo.

## Feuille de route

**Mesurer le premier contact jusqu'au bout.** Lire et répondre sont éprouvés sur le
vrai site. Ouvrir une conversation depuis une annonce l'est jusqu'au bouton
« Contacter », pas au-delà : il faut un premier message réel, écrit à quelqu'un à qui
l'on veut vraiment écrire, pour voir le formulaire et confirmer l'envoi par
recomptage.

Une note sur un revirement, parce qu'il vaut mieux le dire que le laisser découvrir :
cette feuille de route annonçait que l'autonomie serait « un niveau explicite et non
un défaut ». Le niveau livré envoie. Un outil fait pour négocier et livré muet ne
négocie pas, et la friction serait retombée sur la seule personne qui avait déjà
décidé. Le plafond sur les conversations ouvertes s'est resserré en échange, parce que
c'est désormais la seule barrière devant l'irréversible.

**Paginer une boîte et une conversation.** L'outil lit ce que la page charge à
l'ouverture : le site annonce des pages de cinquante messages, et une page de la liste.
Au-delà, il le **dit** au lieu de faire semblant. Une liste qui continue rend une
ligne `!!`, et une conversation plus longue que sa première page se lit mais refuse
la réponse, parce qu'un compte partiel ne peut pas confirmer un envoi. Faire défiler
comme une personne lèverait cette limite. Et **les pièces jointes et les photos**
d'une conversation, qui ne sont pas lues du tout aujourd'hui.

**Alléger l'image.** 2,2 Go, c'est le prix d'un vrai navigateur, mais une
partie se récupère. Une variante sans visualiseur enlève 520 Mo pour qui se
rattache à son propre navigateur. Une machine Java taillée sur mesure en enlève
encore une centaine. Et les bibliothèques installées avec Chromium sont un
sur-ensemble de ce qu'il lie vraiment. Premier gain déjà pris : 942 Mo, en
ordonnant deux instructions du Dockerfile pour que le navigateur ne soit pas
stocké deux fois.

**La connexion au site** sans passer par le visualiseur, pour qui préfère mettre
des identifiants dans le fichier compose. Ce restera une option et non le défaut :
un mot de passe de place de marché en clair est un mauvais échange contre un geste
qu'on ne fait qu'une fois.

## Usage responsable

C'est un outil d'automatisation personnelle. Il pilote votre navigateur et votre
session, à un rythme humain, et lit des pages que vous pourriez ouvrir vous-même.
L'accès automatisé est contraire aux conditions d'utilisation du site, donc ce que
vous en faites vous regarde. Gardez-le pour vos propres recherches et vos propres
conversations : il n'existe délibérément aucun moyen d'écrire à plusieurs personnes
à la fois, et il n'y en aura jamais.

Cette phrase était une intention tant que la messagerie n'existait pas. Maintenant
qu'elle existe, trois choses la tiennent : une conversation par annonce et pour
toujours, un plafond sur les conversations ouvertes et non sur les réponses, et
aucune boucle dans le chemin d'envoi, ce qu'un test vérifie. Et une règle qu'aucun
code ne peut tenir à votre place, écrite là où un assistant la relit à chaque tour :
on n'énonce jamais un fait faux. Les seuls faits d'une négociation sont ce que
l'autre vous a écrit et ce que montrent ses propres photos.

## Licence

MIT. Voir [LICENSE](LICENSE).

Projet indépendant, non affilié à Leboncoin.
