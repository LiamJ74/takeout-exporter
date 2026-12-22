package com.liam.takeout.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DbTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun sentStoreRoundTripAndUpsert() {
        val s = RoomSentStore(db.sentDao())
        assertNull(s.sentHash("A", "x.jpg"))
        s.recordSent("A", "x.jpg", "h1")
        assertEquals("h1", s.sentHash("A", "x.jpg"))
        assertNull(s.sentHash("B", "x.jpg"))
        s.recordSent("A", "x.jpg", "h2")
        assertEquals("h2", s.sentHash("A", "x.jpg"))
    }

    @Test
    fun campaignSaveLoadUpdate() {
        val dao = db.campaignDao()
        assertNull(dao.load())
        val st = CampaignState("job", "user", 5, 2, mapOf("s3" to listOf("a.jpg")))
        dao.save(st.toEntity())
        assertEquals(st, dao.load()!!.toState())
        dao.save(st.copy(currentPart = 3).toEntity())
        assertEquals(3, dao.load()!!.toState().currentPart)
    }
}
