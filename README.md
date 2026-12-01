# AdvancedCrates v0.1.0

Prototype Paper 26.2 / Java 25. Clés gratuites, récompenses garanties, menus, animations, hologrammes, historique, sauvegarde YAML et mise à jour au redémarrage. Pas de bot Discord.

## MineStrator
1. Vérifier la disponibilité de Paper 26.2 et Java 25.
2. Télécharger AdvancedCrates.jar depuis Releases après réussite du workflow.
3. Arrêter le serveur, placer le JAR dans plugins/, redémarrer.
4. Dans plugins/AdvancedCrates/config.yml, renseigner pack.sha1 avec le contenu de ResourcePack.zip.sha1 publié dans https://github.com/BestGameClips/AdvancedCrates-RessourcesPacks/releases .
5. Exécuter /ac reload puis /ac pack.

## Test
/ac daily common ; /ac preview common ; /ac open common ; /ac rewards.
Administrateur : /ac admin, /ac create ID, /ac givekey ID JOUEUR N, /ac setlocation ID, /ac addreward ID MATERIAL N, /ac backup, /ac update install.

Les récompenses sont enregistrées avant l'animation. Une panne entre la suppression des récompenses en attente et la sauvegarde de l'inventaire peut néanmoins provoquer une perte. Tester avant production. Les intégrations Vault/LuckPerms/PlaceholderAPI, les clés physiques et le stockage SQL ne sont pas encore implémentés. Les modèles du pack sont utilisés dans les menus.

Les mises à jour automatiques restent désactivées par défaut. Activer uniquement après validation sur serveur de test. Conserver le nom AdvancedCrates.jar et vérifier le dossier de mise à jour Paper.
