# Suivi dotation — application Android (v0.1 : écran Distribution)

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

Où vous voulez dans la mémoire interne ou la carte SD, par exemple `Documents/Dotation/`.
L'application ne cherche pas le fichier : au premier lancement, **Choisir le tableur** ouvre le sélecteur
de fichiers Android ; vous sélectionnez le .xlsx une fois, l'application mémorise l'autorisation.

À éviter : un fichier dans un dossier de synchronisation (Google Drive, OneDrive…) ouvert en « fichier en ligne »,
et le dossier `Android/data` (inaccessible). Si le fichier est déplacé ou renommé, le re-sélectionner.

## 3. Utilisation (Distribution)

Accueil > Section > élève > cocher les articles remis > saisir le n° de série du gilet
> vérifier la date > faire signer l'élève au doigt > **Valider la remise**.

Contrôles faits par l'application : n° de série obligatoire pour un gilet, refus d'un n° de série déjà
attribué (toutes sections), signature obligatoire dès qu'un article est remis.

## 4. Ce qui est enregistré, et où

- Dans le tableur : date de chaque article coché ; n° de série (colonne « N° de série du gilet ») ;
  mention « Signé sur tablette le jj/mm/aaaa » dans la colonne « Signature de l'élève ».
- Dans le dossier de l'application (`Android/data/fr.dotation.suivi/files/` — visible avec un gestionnaire de fichiers
  sur la plupart des téléphones, ou en branchant le téléphone au PC) :
  - `signatures/` : une image PNG par signature ;
  - `sauvegardes/` : copie du tableur **avant** la première modification de chaque session.

Au retour sur le PC, ouvrir le tableur : tous les statuts, la synthèse et les commandes sont recalculés
automatiquement (les valeurs calculées en mémoire sont volontairement retirées par l'application).

## 5. Règles à respecter

- **Ne pas modifier la structure du tableur** (insérer/supprimer des colonnes, déplacer des colonnes) :
  l'application vérifie les en-têtes à l'ouverture et refuse un fichier dont la structure a changé.
- **Un seul exemplaire à la fois** : pendant que le fichier est sur le téléphone, ne pas le modifier sur le PC
  (sinon l'un des deux jeux de modifications serait perdu).
- Les signatures PNG sont des données personnelles : le téléphone doit être protégé (verrouillage, chiffrement).

## 6. Suite prévue

Écran Mesures (taille, gilet selon le sexe, latéralité, « Déjà équipé »), décharge PDF par élève et par séance.
