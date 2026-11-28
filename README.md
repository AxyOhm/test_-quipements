# Suivi dotation — application Android (v0.3 : Distribution + Mesures + clé USB)

Application autonome (aucun compte, aucun serveur, aucune connexion Internet) qui lit le tableur
`suivi_dotation_eleves_policiers.xlsx` et **écrit directement dans ses cellules** :
date de perception de chaque article, n° de série du gilet, trace de signature.
La mise en forme, les listes déroulantes, les formules et la charte du tableur ne sont pas touchées.

## 1. Obtenir l'APK avec GitHub (une seule fois)

1. Créer un dépôt GitHub (de préférence **privé**) et y envoyer tout le contenu de ce dossier
   (`git init`, `git add .`, `git commit`, `git push`, ou « Upload files » sur le site).
   La branche doit s'appeler `main`.
2. Onglet **Actions** du dépôt : le workflow « Construire l'APK » démarre seul à chaque envoi
   (ou bouton **Run workflow**). Compter 3 à 6 minutes.
3. Ouvrir l'exécution terminée, section **Artifacts** : télécharger `suivi-dotation-apk`
   (un .zip contenant `app-debug.apk`).
4. Copier `app-debug.apk` sur le téléphone et l'ouvrir. Android demande d'autoriser
   l'installation depuis cette source (Réglages > Applications > Accès spécial > Installer des applications inconnues).

Si la compilation échoue : ouvrir l'exécution en échec, copier le journal d'erreur (étape « Compiler l'APK »)
et le transmettre pour correction.

## 2. Où mettre le tableur sur le téléphone

**Dans le dossier Téléchargements** (`Download`, par exemple `Download/Dotation/suivi_dotation.xlsx`).
Au premier lancement, **Choisir le tableur** ouvre le sélecteur de fichiers Android directement sur ce dossier ;
vous sélectionnez le .xlsx une fois, l'application mémorise l'autorisation. Si le fichier est déplacé ou renommé,
le re-sélectionner.

Tout ce que l'application produit est rangé au même endroit (voir §4) : un seul dossier à connaître.

## 3. Utilisation

Accueil > Section > choisir le mode **Mesures** (à gauche) ou **Distribution** (à droite) ; le dernier mode utilisé est mémorisé > toucher un élève.
Sur une fiche, **glisser le doigt vers la gauche / la droite** (ou les boutons ‹ ›) passe à l'élève suivant / précédent,
dans le même mode ; les boutons « Mesures » / « Distribution » changent de mode sans quitter l'élève.
Si des saisies ne sont pas enregistrées, l'application demande confirmation avant de changer de fiche.

**Distribution** : cocher les articles remis > saisir le n° de série du gilet > vérifier la date > faire signer
l'élève au doigt > **Valider la remise**. Un article déjà perçu peut être « remis à nouveau » (remplacement) :
la nouvelle date remplace l'ancienne dans le tableur. La zone de signature n'est pas sensible au balayage.

**Mesures** : sexe, ceinturon, gilet (liste limitée aux tailles du sexe choisi), latéralité, et articles déjà détenus
à l'arrivée (« Déjà équipé ») > **Enregistrer les mesures**.

Contrôles faits par l'application : n° de série obligatoire pour un gilet, refus d'un n° de série déjà attribué
(toutes sections), gilet cohérent avec le sexe, signature obligatoire dès qu'un article est remis.

## 4. Ce qui est enregistré, et où

- Dans le tableur : date de chaque article coché ; n° de série (colonne « N° de série du gilet ») ;
  mention « Signé sur tablette le jj/mm/aaaa » dans la colonne « Signature de l'élève » : **seule la dernière date
  de signature est conservée** (elle écrase la précédente) ; chaque article garde sa propre date de perception ;
  l'historique complet est dans les décharges PDF.
- **Une décharge PDF par élève et par séance de remise** (date, heure, équipements perçus avec leur désignation et le
  n° de série du gilet, signature), rangée dans le dossier du jour :

  `Download/Dotation/jj-mm-aaaa/S1_NOM_Prenom_HHMM.pdf`

  (visible dans l'application « Fichiers » du téléphone, ou en branchant le téléphone au PC ; le caractère « / » étant
  interdit dans un nom de dossier, la date s'écrit avec des tirets). Le chemin exact s'affiche après chaque validation.
- `Download/Dotation/sauvegardes/avant_AAAA-MM-JJ_HHMMSS.xlsx` : copie du tableur **avant la première modification de la journée**
  (une sauvegarde par jour de travail).
- Avant Android 10, ces fichiers sont rangés dans le dossier de l'application (`Android/data/fr.dotation.suivi/files/`).

Au retour sur le PC, ouvrir le tableur : tous les statuts, la synthèse et les commandes sont recalculés
automatiquement (les valeurs calculées en mémoire sont volontairement retirées par l'application).

## 4 bis. Travailler sur une clé USB (au choix)

L'application peut tout ranger — **tableur, copies de sauvegarde, décharges PDF** — dans un dossier choisi par
l'utilisateur, par exemple sur une clé USB-C / carte SD. Rien n'est alors écrit dans la mémoire du téléphone.

1. Copier le tableur sur la clé depuis le PC, de préférence dans un dossier `Dotation` (clé formatée en exFAT ou FAT32).
2. Brancher la clé au téléphone (USB-C / adaptateur OTG).
3. Accueil > **Choisir un dossier de travail** : dans le sélecteur Android, choisir la clé dans le menu latéral,
   ouvrir (ou créer) le dossier `Dotation`, puis **Utiliser ce dossier** > **Autoriser**.
   (Certains téléphones refusent la racine de la clé : choisir alors un dossier, pas la clé elle-même.)
4. Accueil > **Ouvrir un tableur du dossier de travail** > choisir le .xlsx. L'autorisation est mémorisée.

Résultat dans le dossier de travail : `suivi_dotation.xlsx` (modifié en place), `sauvegardes/avant_AAAA-MM-JJ_HHMMSS.xlsx`,
`jj-mm-aaaa/S1_NOM_Prenom_HHMM.pdf`. **Revenir à Téléchargements** rétablit le fonctionnement par défaut.

Si la clé est retirée : l'écriture du tableur échoue (message, rien n'est perdu : le tableur est rechargé à la
reconnexion) ; les PDF et sauvegardes sont, eux, rangés provisoirement dans Téléchargements avec un avertissement.
La clé contient des données personnelles (noms, signatures) : la ranger comme un support sensible, ne pas la laisser
sans surveillance.

## 5. Règles à respecter

- **Ne pas modifier la structure du tableur** (insérer/supprimer des colonnes, déplacer des colonnes) :
  l'application vérifie les en-têtes à l'ouverture et refuse un fichier dont la structure a changé.
- **Un seul exemplaire à la fois** : pendant que le fichier est sur le téléphone, ne pas le modifier sur le PC
  (sinon l'un des deux jeux de modifications serait perdu).
- Les PDF (nom, équipements, signature) sont des données personnelles : le téléphone doit être protégé (verrouillage, chiffrement).

## 6. Suite prévue

Selon les retours du test terrain.
