package com.liam.takeout.cloud

import java.io.IOException
import java.net.URI
import java.util.UUID

enum class Kind(val title: String, val defaultPort: Int) {
    S3("S3", 443), WEBDAV("WebDAV", 443), FTP("FTP", 21), SFTP("SFTP", 22), SCP("SCP", 22),
    KDRIVE("kDrive", 443); // driveId porté par Storage.bucket
    val isSsh get() = this == SFTP || this == SCP
    val usesHost get() = this == FTP || isSsh
}

/** Un stockage distant. Le secret (clé secrète, mot de passe, clé privée SSH) n'est jamais ici. */
data class Storage(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val kind: Kind = Kind.S3,
    // S3 compatible (AWS, Cloudflare R2, Backblaze B2, MinIO…)
    val endpoint: String = "",
    val region: String = "us-east-1",
    val bucket: String = "",
    val accessKey: String = "",
    val pathStyle: Boolean = true,
    // WebDAV
    val url: String = "",
    // FTP / SFTP / SCP
    val host: String = "",
    val port: Int = 0,
    val tls: Boolean = false,           // FTPS explicite (AUTH TLS)
    val user: String = "",
    // commun : préfixe S3, dossier WebDAV/FTP/SSH
    val folder: String = "",
    val hostKey: String? = null,        // SSH : clé d'hôte (base64) acceptée à la 1re connexion
) {
    val displayName: String get() = name.ifBlank {
        when (kind) {
            Kind.S3 -> bucket
            Kind.WEBDAV -> runCatching { URI(url.trim()).host }.getOrNull() ?: url
            else -> host
        }
    }

    /** Clé distante : dossier + nom. FTP/SSH gardent un dossier absolu (« /srv/… »), S3/WebDAV sont relatifs. */
    fun key(fileName: String): String {
        val raw = folder.trim()
        val f = if (kind.usesHost) raw.trimEnd('/') else raw.trim('/', ' ')
        return when {
            f.isNotEmpty() -> "$f/$fileName"
            kind.usesHost && raw.startsWith("/") -> "/$fileName"
            else -> fileName
        }
    }
}

enum class Reason { AUTH, DENIED, NOT_FOUND, HTTP, BAD_CONFIG, BAD_RESPONSE, HOST_KEY_CHANGED }

/** Erreur de stockage ; le texte affiché est localisé côté Android à partir de [reason]. */
class CloudException(val reason: Reason, val code: Int = 0, val detail: String? = null) :
    IOException(listOfNotNull(reason.name, code.takeIf { it != 0 }?.toString(), detail).joinToString(" "))

/** État de reprise d'un envoi, persisté avec lui. */
class Resume(
    var uploadId: String? = null,                    // S3 multipart en cours
    val etags: MutableList<String> = mutableListOf(), // parties S3 déjà envoyées
    var started: Boolean = false,                    // FTP/SFTP : un essai a déjà écrit côté serveur
)
