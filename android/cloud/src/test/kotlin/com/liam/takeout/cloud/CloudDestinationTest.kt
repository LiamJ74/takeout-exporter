package com.liam.takeout.cloud

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class CloudDestinationTest {
    private val tmp = createTempDirectory("cd").toFile()
    private val storage = Storage(kind = Kind.S3, folder = "photos")

    @AfterTest fun clean() { tmp.deleteRecursively() }

    private class Fake(val fail: Boolean = false, val has: Boolean = false) : Backend {
        var key: String? = null; var bytes: ByteArray? = null; var existsKey: String? = null
        override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit) {
            this.key = key; bytes = file.readBytes()
            if (fail) throw CloudException(Reason.HTTP, 500)
        }
        override fun delete(key: String) {}
        override fun link(key: String) = key
        override fun exists(key: String): Boolean { existsKey = key; return has }
    }

    @Test fun sendUploadsAtKeyAndCleansTemp() {
        val fake = Fake()
        CloudDestination("d", fake, storage, tmp).send("a/b.jpg", "hello".byteInputStream(), 5)
        assertEquals("photos/a/b.jpg", fake.key)
        assertEquals("hello", fake.bytes!!.decodeToString())
        assertEquals(0, tmp.list()!!.size)
    }

    @Test fun sendCleansTempWhenUploadThrows() {
        val d = CloudDestination("d", Fake(fail = true), storage, tmp)
        assertFailsWith<CloudException> { d.send("x.jpg", "hi".byteInputStream(), 2) }
        assertEquals(0, tmp.list()!!.size)
    }

    @Test fun existsDelegatesWithKey() {
        val fake = Fake(has = true)
        assertTrue(CloudDestination("d", fake, storage, tmp).exists("a/b.jpg"))
        assertEquals("photos/a/b.jpg", fake.existsKey)
    }

    @Test fun factoryPicksBackend() {
        assertIs<S3Backend>(backend(Storage(kind = Kind.S3, endpoint = "https://s3.example.com", bucket = "b"), "s"))
        assertIs<KDriveBackend>(backend(Storage(kind = Kind.KDRIVE, bucket = "123"), "tok"))
    }
}
