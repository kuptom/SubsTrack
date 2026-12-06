package com.substrack.data

import androidx.room.Room
import org.junit.Assert.assertNotNull
import org.junit.Ignore
import org.junit.Test

/**
 * Historical probe (kept for reference): Room's in-memory database cannot run in plain
 * JVM unit tests — it needs the Android framework SQLite or Robolectric, neither of
 * which is on the unit-test classpath. DAO logic is tested via StubSubscriptionDao
 * instead. The probe intentionally casts null to Context, so it is ignored rather than
 * deleted to preserve the record.
 */
class ProbeInMemoryTest {
    @Test
    @Ignore("Room in-memory does not work in plain JVM unit tests; see class comment")
    fun probeInMemoryRoom() {
        val db = Room.inMemoryDatabaseBuilder(null as android.content.Context, SubscriptionDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        assertNotNull(db.subscriptionDao())
        db.close()
    }
}
