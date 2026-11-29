# FreeLauncher 4 — VOD et icônes Freebox

## Nouveautés
- Icônes vectorielles retravaillées dans l'esprit visuel Freebox Révolution (outils croisés, cube d'applications, clap de cinéma).
- Dans **Applications**, nouvelle entrée **Films et séries (M3U)**.
- Lecture des entrées VOD d'une playlist M3U active, avec filtres Tout / Films / Séries.
- Affiche `tvg-logo` prioritaire quand la playlist en fournit une.
- Sinon, recherche d'affiche via TMDB (API v3) si une clé est renseignée.
- Lecteur vidéo ExoPlayer pour les URL de la playlist.

## Configuration
1. Ouvrir **Télévision > Mes listes** et ajouter/activer la playlist M3U.
2. Revenir à **Applications > Films et séries (M3U)**.
3. Choisir **Clé TMDB** et coller une clé API v3 TMDB.
4. Les affiches de la playlist (`tvg-logo`) sont utilisées en priorité ; TMDB sert de complément si l'URL de logo est absente.

La classification M3U repose sur `group-title` et le nom de l'entrée : les termes film/movie/VOD/cinéma sont reconnus comme films ; série/series/saison/season/épisode/episode/TV show comme séries. Les fichiers vidéo `.mkv`, `.mp4`, `.avi` et `.mov` sont aussi reconnus comme films.

## Limites actuelles
- Le catalogue VOD est actuellement prévu pour une source **M3U**. Les comptes Xtream ne sont pas encore interrogés pour leurs catalogues `get_vod_streams` et `get_series`.
- Pour une playlist M3U, les épisodes sont affichés comme entrées individuelles lorsque le fournisseur les expose ainsi.
- TMDB ne garantit pas une correspondance correcte pour les titres ambigus ; les logos `tvg-logo` restent prioritaires.
- La clé TMDB est stockée localement dans les préférences privées de l'application.
