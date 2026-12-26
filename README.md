# Mon Prog Rugby

Programme des matchs de rugby à la télé, avec équipes favorites et classements Top 14 / Pro D2. L'appli lit le programme sur agendatv-rugby.com et les classements sur sports.orange.fr à chaque ouverture.

## Installer sur Android

1. Ouvre la page **Releases** du dépôt sur ton téléphone (lien « Releases » à droite de la page du dépôt).
2. Télécharge `MonProgRugby.apk` de la dernière version.
3. Ouvre le fichier. Android demande d'autoriser l'installation depuis Chrome : accepte, puis Installer.

Les nouvelles versions s'installent par-dessus l'ancienne, favoris conservés.

## Ouvrir une chaîne dans Loopix TV

Touche le bouton ▶ d'une chaîne : son nom est copié et Loopix TV (`com.looman.iptv`) s'ouvre.

Si le service d'accessibilité « Mon Prog Rugby » est activé (proposé au premier appui), l'appli ouvre la recherche de Loopix, tape le nom et lance la chaîne française correspondante. Si elle n'en trouve pas, elle laisse les résultats à l'écran. Le service n'agit que dans Loopix, après un appui sur ▶.

## Compiler

Chaque push sur `main` lance le workflow GitHub Actions « Compiler l'APK », qui publie l'APK dans une nouvelle release.
