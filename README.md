# GeminiAutoReply Pro (Android)

Application Android native (Kotlin + Jetpack Compose) de répondeur WhatsApp / WhatsApp Business propulsée par l'API Google Gemini, conçue pour dépasser AutoResponder WA et WhatsAuto.

## Fonctionnalités clés

1. **Répondeur WhatsApp natif sur téléphone (sans groupes)**
   - Fonctionne via `NotificationListenerService` + `RemoteInput` sur WhatsApp et WhatsApp Business.
   - **Exclusion stricte des groupes sur 5 niveaux** (`FLAG_GROUP_SUMMARY`, `EXTRA_IS_GROUP_CONVERSATION`, `MessagingStyle.isGroupConversation`, `EXTRA_CONVERSATION_TITLE`, heuristique de titre).
   - **Regroupement intelligent (Debounce)** : fusionne les messages rafale d'un même contact en une seule réponse fluide.
2. **8 listes dédiées avec règles indépendantes**
   - `Tous`, `Amour`, `Famille`, `Amis`, `Collègues`, `Connaissances`, `Patients`, `Inconnus`.
   - Chaque liste possède son mode (`Pilote auto`, `Copilote à valider en 1 clic`, `Silence + synthèse`) et sa consigne de ton personnalisable.
3. **Import et sélection des contacts + fichiers**
   - Import direct depuis le **répertoire Android** avec recherche et sélection multiple.
   - Import de fichiers **CSV** (`nom,telephone,categorie,note`) et **vCard (.vcf)**.
   - Import de **fichiers de connaissances** (`.txt`, `.md`, `.csv`, `.json`) pour horaires, tarifs, protocoles patients.
4. **Clonage de votre style à partir de vos conversations**
   - Import d'exports WhatsApp (`.txt` ou `.zip`, formats Android et iOS).
   - Extraction de votre **ADN stylistique** par catégorie via Gemini + exemples réels (Few-Shot) injectés à chaque réponse.
5. **Détection hybride des urgences**
   - Moteur instantané hors-ligne par mots-clés critiques + classification sémantique IA (`LOW`, `MEDIUM`, `CRITICAL`).
   - Notification haute priorité sonore/vibrante + option de message tampon rassurant.
6. **Synthèse des conversations**
   - Synthèse automatique quotidienne (WorkManager) et à la demande (24h ou 7 jours) structurée : Urgences, Actions à faire, Conversations réglées, Synthèse par catégorie.

## Compiler l'APK automatiquement avec GitHub Actions (sans Android Studio)

1. Créez un dépôt GitHub (ou remplacez le contenu de votre dépôt existant) et envoyez tous les fichiers de ce dossier à la racine.
2. Ouvrez l'onglet **Actions** sur GitHub : le workflow `Build GeminiAutoReply Pro APK` démarre automatiquement (Java 17 + Gradle 8.9).
3. Une fois le build terminé (environ 2 à 3 minutes), téléchargez l'artefact **`GeminiAutoReplyPro-debug-apk`** et installez l'APK sur votre téléphone Android.

## Premiers pas sur le téléphone

1. Ouvrez **Réglages** dans l'application et collez votre clé API Google AI Studio (`https://aistudio.google.com/`).
2. Modèle recommandé par défaut : `gemini-3.5-flash-lite` (réponses rapides) et `gemini-3.8-flash` (synthèses & analyse de style).
3. Dans **Accueil**, activez l'accès aux notifications Android pour **GeminiAutoReply Pro**.
4. Dans **Listes**, importez vos contacts dans les 8 listes.
5. Dans **Style IA**, importez 2 ou 3 exports WhatsApp (`.txt` ou `.zip`) pour entraîner votre clone.
6. Testez avec le **Simulateur de réponse IA** sur l'Accueil avant d'activer le commutateur principal.

7. **Sauvegarde Google Drive & Intégration Google Agenda**
   - Dans **Réglages**, exportez ou restaurez toute votre base (contacts, 8 listes, ADN stylistique, documents) en `.json` directement vers **Google Drive** ou le stockage local.
   - Chaque rendez-vous détecté par Gemini dans vos discussions apparaît dans **Accueil** avec un bouton **Ajouter à Google Agenda** pré-rempli en un clic.
