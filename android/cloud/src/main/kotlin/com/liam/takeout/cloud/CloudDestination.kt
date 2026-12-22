package com.liam.takeout.cloud

import com.liam.takeout.engine.Destination
import java.io.File
import java.io.InputStream

fun backend(s: Storage, secret: String, onHostKey: (String) -> Unit = {}): Backend = when (s.kind) {
    Kind.S3 -> S3Backend(s, secret)
    Kind.WEBDAV -> WebDavBackend(s, secret)
    Kind.FTP -> FtpBackend(s, secret)
    Kind.SFTP, Kind.SCP -> SshBackend(s, secret, onHostKey)
    Kind.KDRIVE -> KDriveBackend(s.bucket, secret) // bucket = drive id
}

/** Adaptateur moteur → stockage distant. Pas de reprise intra-photo : un échec renvoie la photo entière au rerun. */
class CloudDestination(
    override val name: String,
    private val backend: Backend,
    private val storage: Storage,
    private val tmpDir: File,
) : Destination {
    override fun exists(relPath: String) = backend.exists(storage.key(relPath))

    override fun send(relPath: String, source: InputStream, size: Long) {
        val tmp = File.createTempFile("send", ".tmp", tmpDir)
        try {
            tmp.outputStream().use { copy(source, it, 0) { } }
            backend.upload(tmp, storage.key(relPath), Resume()) { }
        } finally {
            tmp.delete()
        }
    }
}
