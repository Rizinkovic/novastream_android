package com.songrichard.novastream.core

enum class Lang(val tag: String, val native: String) {
    Fr("fr", "Français"),
    En("en", "English");

    companion object {
        fun fromTag(t: String?): Lang = entries.firstOrNull { it.tag == t } ?: Fr
    }
}

/** One translatable string. Plain Kotlin (no resource lookup) so it works identically in the UI and in the service. */
class T(private val en: String, private val fr: String) {
    fun get(l: Lang): String = if (l == Lang.Fr) fr else en
    fun fmt(l: Lang, vararg a: Any?): String = String.format(get(l), *a)
}

/** Every user-visible string, English / French. Default language of the app is French. */
object S {
    // ── splash / shell ──────────────────────────────────────────────────────
    val byAuthor = T("By SONG RICHARD", "By SONG RICHARD")
    val splashLoading = T("Loading…", "Chargement…")
    val splashEngine = T("Preparing download engine…", "Préparation du moteur de téléchargement…")
    val tagline = T("Download from any platform, instantly", "Téléchargez depuis n'importe quelle plateforme")
    val navHome = T("Home", "Accueil")
    val navDownloads = T("Downloads", "Téléchargements")
    val navSettings = T("Settings", "Paramètres")

    // ── home ────────────────────────────────────────────────────────────────
    val pasteHint = T("Paste your link here or auto-detect", "Collez votre lien ici ou détection auto")
    val paste = T("Paste", "Coller")
    val reminder = T(
        "Reminder: respect creators' work and intellectual property rights.",
        "Rappel : respectez le travail des créateurs et la propriété intellectuelle.",
    )
    val openSocial = T("Open a social app to copy a link", "Ouvrez une appli pour copier un lien")
    val recent = T("Recent downloads", "Téléchargements récents")
    val viewAll = T("View all", "Tout voir")
    val download = T("Download", "Télécharger")
    val nowPlaying = T("Now playing", "Lecture en cours")
    val noLyrics = T("No lyrics found for this track", "Aucune parole trouvée pour ce titre")
    val setContact = T("Contact the developer", "Contacter le développeur")
    val contactEmail = T("Email", "E-mail")
    val contactWebsite = T("Website", "Site web")
    val downloadVideo = T("Download video", "Télécharger la vidéo")
    val downloadMp3 = T("Download audio", "Télécharger l'audio")
    val playerSpeed = T("Speed", "Vitesse")
    val modeVideo = T("Video", "Vidéo")
    val modeAudio = T("Audio", "Audio")
    val audioFormat = T("Audio format", "Format audio")
    val fmtM4a = T("M4A · no conversion", "M4A · sans conversion")
    val fmtMp3 = T("MP3 · universal", "MP3 · universel")
    val audioFormatHint = T(
        "MP3 works with every music player and car stereo. M4A keeps the original AAC sound without converting: a little faster.",
        "Le MP3 fonctionne avec tous les lecteurs et autoradios. Le M4A garde le son AAC d'origine sans conversion : un peu plus rapide.",
    )
    val miniClose = T("Stop playback", "Arrêter la lecture")
    val resolution = T("Resolution", "Résolution")
    val mp3Quality = T("MP3 quality (kbps)", "Qualité MP3 (kbps)")
    val playlist = T("Download entire playlist", "Télécharger toute la playlist")
    val playlistHint = T("Each item is saved as its own numbered file.", "Chaque élément est enregistré dans son propre fichier numéroté.")
    val linkDetected = T("Link detected in your clipboard", "Lien détecté dans le presse-papier")
    val linkReceived = T("Link received", "Lien reçu")
    val dismiss = T("Dismiss", "Ignorer")
    val invalidUrl = T(
        "Invalid or unsafe link. Only http/https links are accepted.",
        "Lien invalide ou dangereux. Seuls les liens http/https sont acceptés.",
    )
    val addedToQueue = T("Added to your downloads", "Ajouté à vos téléchargements")
    val alreadyQueued = T("This link is already in your downloads", "Ce lien est déjà dans vos téléchargements")
    val nowDownloading = T("Downloading now", "En cours de téléchargement")
    val supportedTitle = T("Works with", "Compatible avec")
    val supportedBody = T(
        "TikTok, Instagram, Facebook, X (Twitter), YouTube, Snapchat and 1000+ other sites. No account needed.",
        "TikTok, Instagram, Facebook, X (Twitter), YouTube, Snapchat et plus de 1000 autres sites. Aucun compte requis.",
    )
    val engineLoading = T("Download engine is starting…", "Le moteur de téléchargement démarre…")
    val engineError = T("The download engine failed to start.", "Le moteur de téléchargement n'a pas démarré.")
    val notifPermTitle = T("Show download progress?", "Afficher la progression ?")
    val notifPermBody = T(
        "Allow notifications to follow your downloads in the notification shade.",
        "Autorisez les notifications pour suivre vos téléchargements dans la barre de notifications.",
    )
    val allow = T("Allow", "Autoriser")
    val notNow = T("Not now", "Plus tard")
    val storagePermNeeded = T("Storage permission is needed to save files.", "L'autorisation de stockage est nécessaire pour enregistrer les fichiers.")

    // ── downloads ───────────────────────────────────────────────────────────
    val tabAll = T("All", "Tous")
    val tabVideos = T("Videos", "Vidéos")
    val tabMusic = T("Music", "Musique")
    val actionRename = T("Rename", "Renommer")
    val renameFailed = T("This file could not be renamed.", "Impossible de renommer ce fichier.")
    val save = T("Save", "Enregistrer")
    val actionDeleteOne = T("Delete file", "Supprimer le fichier")
    val playAll = T("Play all", "Tout lire")
    val shuffle = T("Shuffle", "Aléatoire")
    val noSoundAtSource = T("no sound at source", "source sans son")
    val tabFailed = T("Failed", "Échoués")
    val emptyDownloads = T("Nothing here yet. Your downloads will appear here.", "Rien ici pour le moment. Vos téléchargements apparaîtront ici.")
    val today = T("Today", "Aujourd'hui")
    val yesterday = T("Yesterday", "Hier")
    val statusQueued = T("Queued", "En attente")
    val statusWaiting = T("Waiting for Wi-Fi", "En attente du Wi-Fi")
    val statusFetching = T("Fetching info…", "Récupération des infos…")
    val statusDownloading = T("Downloading", "Téléchargement")
    val statusProcessing = T("Processing…", "Traitement…")
    val statusSaving = T("Saving…", "Enregistrement…")
    val statusPaused = T("Paused", "En pause")
    val statusDone = T("Done", "Terminé")
    val statusFailed = T("Failed", "Échec")
    val statusCancelled = T("Cancelled", "Annulé")
    val retrying = T("Trying another route…", "Essai d'une autre méthode…")
    val actionPause = T("Pause", "Pause")
    val actionResume = T("Resume", "Reprendre")
    val actionCancel = T("Cancel", "Annuler")
    val actionRetry = T("Retry", "Réessayer")
    val actionOpen = T("Open", "Ouvrir")
    val actionShare = T("Share", "Partager")
    val actionDelete = T("Remove from list", "Retirer de la liste")
    val actionDeleteFile = T("Delete file too", "Supprimer aussi le fichier")
    val actionCopyLink = T("Copy link", "Copier le lien")
    val actionDetails = T("Error details", "Détails de l'erreur")
    val actionClearDone = T("Clear finished", "Effacer les terminés")
    val close = T("Close", "Fermer")
    val copied = T("Copied", "Copié")
    val copy = T("Copy", "Copier")
    val speedLabel = T("Speed", "Vitesse")
    val etaLabel = T("ETA", "Restant")
    val fileMissing = T("File not found. It may have been moved or deleted.", "Fichier introuvable. Il a peut-être été déplacé ou supprimé.")
    val noAppToOpen = T("No app can open this file.", "Aucune application ne peut ouvrir ce fichier.")
    val itemOf = T("Item %d/%d", "Élément %d/%d")

    // ── errors (ErrorKind) ──────────────────────────────────────────────────
    val errBot = T(
        "YouTube is asking this network to verify it is not a bot. NovaStream already tried several anonymous routes. Try again in a few minutes, switch between Wi-Fi and mobile data, or update the engine in Settings → Advanced.",
        "YouTube demande de vérifier que ce réseau n'est pas un robot. NovaStream a déjà essayé plusieurs routes anonymes. Réessayez dans quelques minutes, changez de réseau (Wi-Fi / données mobiles) ou mettez le moteur à jour dans Paramètres → Avancé.",
    )
    val errLogin = T(
        "This site asks for a sign-in to show this content. Import a cookies.txt in Settings → Advanced, or use a public link.",
        "Ce site demande une connexion pour afficher ce contenu. Importez un fichier cookies.txt dans Paramètres → Avancé, ou utilisez un lien public.",
    )
    val errPrivate = T("This content is private.", "Ce contenu est privé.")
    val errUnavailable = T("This content is no longer available.", "Ce contenu n'est plus disponible.")
    val errGeo = T("This content is not available in your country.", "Ce contenu n'est pas disponible dans votre pays.")
    val errUnsupported = T("No downloadable video was found at this link.", "Aucune vidéo téléchargeable n'a été trouvée à ce lien.")
    val errRate = T("The site is limiting requests. Wait a few minutes and retry.", "Le site limite les requêtes. Patientez quelques minutes puis réessayez.")
    val errNetwork = T("Network problem. Check your connection and retry — the download will resume.", "Problème réseau. Vérifiez votre connexion et réessayez — le téléchargement reprendra.")
    val errSpace = T("Not enough free storage on this phone.", "Pas assez d'espace de stockage sur ce téléphone.")
    val errPost = T("Converting the file failed. Retry, or turn off “Embed cover art & tags” in Settings.", "La conversion du fichier a échoué. Réessayez ou désactivez « Intégrer pochette et métadonnées » dans les Paramètres.")
    val errEngine = T("Download engine not ready. Restart the app.", "Moteur de téléchargement non prêt. Relancez l'application.")
    val errUnknown = T("Download failed.", "Le téléchargement a échoué.")

    fun error(kind: ErrorKind): T = when (kind) {
        ErrorKind.Bot -> errBot
        ErrorKind.Login -> errLogin
        ErrorKind.Private -> errPrivate
        ErrorKind.Unavailable -> errUnavailable
        ErrorKind.Geo -> errGeo
        ErrorKind.Unsupported -> errUnsupported
        ErrorKind.RateLimit -> errRate
        ErrorKind.Network -> errNetwork
        ErrorKind.NoSpace -> errSpace
        ErrorKind.Postprocess -> errPost
        ErrorKind.Engine -> errEngine
        ErrorKind.Unknown -> errUnknown
    }

    // ── notifications ───────────────────────────────────────────────────────
    val chProgress = T("Download progress", "Progression des téléchargements")
    val chDone = T("Finished downloads", "Téléchargements terminés")
    val chService = T("Background service", "Service en arrière-plan")
    val notifActive = T("%d downloads in progress", "%d téléchargements en cours")
    val notifActiveOne = T("1 download in progress", "1 téléchargement en cours")
    val notifDone = T("Download complete", "Téléchargement terminé")
    val notifTapOpen = T("Tap to open", "Touchez pour ouvrir")
    val notifFailed = T("Download failed", "Échec du téléchargement")
    val notifPaused = T("Paused — tap Resume to continue", "En pause — touchez Reprendre pour continuer")
    val notifTimeout = T("Downloads paused by Android (time limit). Tap to resume.", "Téléchargements mis en pause par Android (limite de durée). Touchez pour reprendre.")

    // ── settings ────────────────────────────────────────────────────────────
    val setDownload = T("Downloads", "Téléchargements")
    val setDefaultQuality = T("Default video resolution", "Résolution vidéo par défaut")
    val setDefaultQualityHint = T(
        "Used for every new download. You can still change it per download on the home screen.",
        "Utilisée pour chaque nouveau téléchargement. Vous pouvez la changer à chaque fois depuis l'accueil.",
    )
    val setDefaultMode = T("Default format", "Format par défaut")
    val setEmbed = T("Embed cover art & tags", "Intégrer pochette et métadonnées")
    val setSubs = T("Subtitles (saved as .srt)", "Sous-titres (enregistrés en .srt)")
    val subEn = T("English", "Anglais")
    val subFr = T("French", "Français")
    val setAppearance = T("Appearance", "Apparence")
    val setTheme = T("Theme", "Thème")
    val themeSystem = T("System", "Système")
    val themeDark = T("Dark", "Sombre")
    val themeLight = T("Light", "Clair")
    val setPalette = T("Color palette", "Palette de couleurs")
    val palBlue = T("Blue", "Bleu")
    val palGreen = T("Green", "Vert")
    val palPink = T("Pink", "Rose")
    val palOrange = T("Orange", "Orange")
    val setLanguage = T("Language", "Langue")
    val setBehavior = T("Behavior", "Comportement")
    val setClipboard = T("Auto-detect links from clipboard", "Détecter automatiquement les liens du presse-papier")
    val setClipboardHint = T("Checked when you open the app. Nothing is ever read in the background.", "Vérifié à l'ouverture de l'appli. Rien n'est jamais lu en arrière-plan.")
    val setAutoStart = T("Start immediately when a link is detected", "Démarrer dès qu'un lien est détecté")
    val setWifi = T("Download on Wi-Fi only", "Télécharger uniquement en Wi-Fi")
    val setParallel = T("Simultaneous downloads", "Téléchargements simultanés")
    val setAdvanced = T("Advanced", "Avancé")
    val setEngine = T("Download engine", "Moteur de téléchargement")
    val setEngineUpdate = T("Update now", "Mettre à jour")
    val setEngineUpdating = T("Updating…", "Mise à jour…")
    val setEngineUpToDate = T("Engine is up to date", "Le moteur est à jour")
    val setEngineUpdated = T("Engine updated", "Moteur mis à jour")
    val setEngineUpdateFailed = T("Update failed — check your connection", "Échec de la mise à jour — vérifiez votre connexion")
    val setAutoUpdate = T("Keep download engine up to date", "Garder le moteur à jour")
    val setCookies = T("Cookies file (optional)", "Fichier cookies (optionnel)")
    val setCookiesHint = T(
        "Last resort only, for content that needs a sign-in (private Instagram/Facebook posts, age-restricted YouTube). Export cookies.txt from a browser you are signed in to. Never used unless you import it.",
        "Dernier recours uniquement, pour les contenus qui exigent une connexion (posts Instagram/Facebook privés, YouTube avec restriction d'âge). Exportez un cookies.txt depuis un navigateur connecté. Jamais utilisé sans votre import.",
    )
    val setCookiesImport = T("Import cookies.txt", "Importer cookies.txt")
    val setCookiesRemove = T("Remove", "Supprimer")
    val setCookiesLoaded = T("cookies.txt imported", "cookies.txt importé")
    val setBattery = T("Unrestricted background downloads", "Téléchargements en arrière-plan sans restriction")
    val setBatteryHint = T(
        "Exclude NovaStream from battery optimisation so very large files are not interrupted.",
        "Excluez NovaStream de l'optimisation de la batterie pour que les très gros fichiers ne soient pas interrompus.",
    )
    val setBatteryOpen = T("Open", "Ouvrir")
    val setAbout = T("About", "À propos")
    val aboutText = T(
        "NovaStream downloads videos and audio to your phone. Use it only for content you have the right to download. No account, no ads, no telemetry.",
        "NovaStream télécharge vidéos et audio sur votre téléphone. Utilisez-le uniquement pour du contenu que vous avez le droit de télécharger. Aucun compte, aucune pub, aucune télémétrie.",
    )
    val version = T("Version", "Version")
    val engineVersion = T("Engine", "Moteur")
    val consentSignedBy = T("Responsibility form accepted on %s", "Formulaire de responsabilité accepté le %s")
    val consentReread = T("Read the form again", "Relire le formulaire")
    val storageLocation = T(
        "Saved to Movies/NovaStream (video) and Music/NovaStream (audio).",
        "Enregistré dans Movies/NovaStream (vidéo) et Music/NovaStream (audio).",
    )

    // ── consent / responsibility form ───────────────────────────────────────
    val consentTitle = T("Responsibility form", "Formulaire de responsabilité")
    val consentIntro = T(
        "Before you start, please read and accept this form. NovaStream needs no account.",
        "Avant de commencer, lisez et acceptez ce formulaire. NovaStream n'exige aucun compte.",
    )
    val consentP1 = T(
        "I will not use NovaStream to download illegal content.",
        "Je n'utiliserai pas NovaStream pour télécharger du contenu illégal.",
    )
    val consentP2 = T(
        "I will not download copyrighted content without the permission of the rights holder. I will only download content that is my own, in the public domain, licensed for download, or that I otherwise have the legal right to keep.",
        "Je ne téléchargerai pas de contenu protégé par le droit d'auteur sans l'autorisation du titulaire des droits. Je ne téléchargerai que du contenu qui m'appartient, qui est dans le domaine public, sous licence autorisant le téléchargement, ou que j'ai légalement le droit de conserver.",
    )
    val consentP3 = T(
        "I am solely responsible for what I download and how I use it, and I will respect the terms of service of each website.",
        "Je suis seul responsable de ce que je télécharge et de l'usage que j'en fais, et je respecterai les conditions d'utilisation de chaque site.",
    )
    val consentP4 = T(
        "NovaStream is provided “as is”, without warranty. Its author, Song Richard, cannot be held liable for my use of the app.",
        "NovaStream est fourni « tel quel », sans garantie. Son auteur, Song Richard, ne peut être tenu responsable de mon utilisation de l'application.",
    )
    val consentPrivacyTitle = T("Privacy", "Vie privée")
    val consentPrivacy = T(
        "No account, no telemetry, no analytics. Settings and history stay on your phone. The app only contacts the sites you download from and GitHub (download-engine updates).",
        "Aucun compte, aucune télémétrie, aucune statistique. Les paramètres et l'historique restent sur votre téléphone. L'application contacte uniquement les sites depuis lesquels vous téléchargez et GitHub (mises à jour du moteur).",
    )
    val consentCheck = T(
        "I have read this form and I certify that I will not use NovaStream to download illegal or copyrighted content without authorisation.",
        "J'ai lu ce formulaire et je certifie que je n'utiliserai pas NovaStream pour télécharger du contenu illégal ou protégé par le droit d'auteur sans autorisation.",
    )
    val consentName = T("Full name", "Nom complet")
    val consentSignHere = T("Sign here with your finger", "Signez ici avec votre doigt")
    val consentClear = T("Clear", "Effacer")
    val consentAccept = T("Accept and continue", "Accepter et continuer")
    val consentDecline = T("Decline and quit", "Refuser et quitter")
    val consentNeeds = T("Tick the box to continue.", "Cochez la case pour continuer.")
}
