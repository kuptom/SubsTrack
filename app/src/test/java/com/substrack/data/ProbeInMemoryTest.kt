package com.substrack.data

import androidx.room.Room
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProbeInMemoryTest {
    @Test
    fun probeInMemoryRoom() {
        val db = Room.inMemoryDatabaseBuilder(null as android.content.Context, SubscriptionDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        assertNotNull(db.subscriptionDao())
        db.close()
    }
}
