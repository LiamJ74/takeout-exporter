package com.liam.takeout.app.dest

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.liam.takeout.cloud.*
import com.liam.takeout.engine.Destination
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

private class FakeSecrets(val m: Map<String, String>) : Secrets { override fun get(id: String) = m[id] }

private class FakeBackend(val onExists: (String) -> Boolean = { false }) : Backend {
    override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit) {}
    override fun delete(key: String) {}
    override fun link(key: String) = ""
    override fun exists(key: String) = onExists(key)
}

private class FakeDest(val f: () -> Boolean) : Destination {
    override val name = "f"
    override fun exists(relPath: String) = f()
    override fun send(relPath: String, source: InputStream, size: Long) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DestinationFactoryTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val secret = "TOP-SECRET-VALUE"
    private val s3 = DestConfig(id = "d1", kind = DestKind.S3, label = "My S3", endpoint = "s3.example.com",
        bucket = "b", accessKey = "AK")

    @Test fun s3BuildsCloudDestinationWithSecretFromStore() {
        var seen: Pair<Storage, String>? = null
        val d = buildDestination(ctx, s3, FakeSecrets(mapOf("d1" to secret)), File("."), { _, _ -> },
            makeBackend = { st, sec, _ -> seen = st to sec; FakeBackend() })
        assertIs<CloudDestination>(d)
        assertEquals(secret, seen!!.second)
        assertEquals(Kind.S3, seen!!.first.kind)
        assertEquals("AK", seen!!.first.accessKey)
        assertFalse(s3.toString().contains(secret))
    }

    @Test fun missingSecretIsEmptyAndKdriveCarriesDriveId() {
        var seen: Pair<Storage, String>? = null
        buildDestination(ctx, DestConfig("k", DestKind.KDRIVE, "kd", driveId = "123"), FakeSecrets(emptyMap()), File("."), { _, _ -> },
            makeBackend = { st, sec, _ -> seen = st to sec; FakeBackend() })
        assertEquals("", seen!!.second)
        assertEquals(Kind.KDRIVE, seen!!.first.kind)
        assertEquals("123", seen!!.first.bucket)
    }

    @Test fun sftpPinsHostKeyAndSurfacesLearnedKey() {
        val cfg = DestConfig("s", DestKind.SFTP, "ssh", host = "h", user = "u", hostKey = "PINNED")
        var st: Storage? = null
        val learned = mutableListOf<Pair<String, String>>()
        buildDestination(ctx, cfg, FakeSecrets(emptyMap()), File("."), { id, fp -> learned += id to fp },
            { s, _, h -> st = s; h("NEWFP"); FakeBackend() })
        assertEquals("PINNED", st!!.hostKey)
        assertEquals(listOf("s" to "NEWFP"), learned)
    }

    @Test fun localBuildsSafDestination() {
        val cfg = DestConfig("l", DestKind.LOCAL, "loc",
            treeUri = "content://com.android.externalstorage.documents/tree/primary%3APhotos")
        assertIs<SafDestination>(buildDestination(ctx, cfg, FakeSecrets(emptyMap()), File("."), { _, _ -> }))
    }

    @Test fun authFailureMapsToReasonKeyWithoutSecret() {
        val r = test(FakeDest { throw CloudException(Reason.AUTH, 403, secret) })
        assertFalse(r.ok)
        assertEquals("destinations_test_reason_auth", r.reasonKey)
        assertFalse(r.toString().contains(secret))
    }

    @Test fun reachableIsOk() {
        assertEquals(TestResult(true), test(FakeDest { false }))
        assertEquals(TestResult(true), test(FakeDest { true }))
    }

    /** The reported crash: KDriveBackend's constructor throws on a non-numeric drive id.
     * Running the real build inside testBuilt must surface it as a result, never throw. */
    @Test fun badKdriveDriveIdDoesNotCrashTest() {
        val cfg = DestConfig("k", DestKind.KDRIVE, "Kdrive", driveId = "not-a-number")
        val r = testBuilt { buildDestination(ctx, cfg, FakeSecrets(emptyMap()), File("."), { _, _ -> }) }
        assertFalse(r.ok)
        assertEquals("destinations_test_reason_bad_config", r.reasonKey)
    }

    @Test fun testBuiltSwallowsAnyThrow() =
        assertEquals(TestResult(false, "destinations_test_reason_http"), testBuilt { error("boom") })
}
