package com.lamart.receptionist

import android.content.Context
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class StoreTest {
    private lateinit var db: Store
    private val customer="+12025550123"
    @Before fun setup() { val c=RuntimeEnvironment.getApplication() as Context; c.deleteDatabase("lam.db"); db=Store(c) }
    @After fun cleanup() { db.close() }
    @Test fun newCustomersDoNotOptIn() { db.customer(customer); assertFalse(db.optedIn(customer)); assertTrue(db.subscribers().isEmpty()) }
    @Test fun stopCancelsPendingPromotionOnly() {
        db.consent(customer,true,"JOIN"); db.enqueue(customer,"offer","PROMO"); db.enqueue(customer,"answer","SERVICE")
        db.consent(customer,false,"STOP")
        assertEquals("CANCELLED",db.outbox().first { it.kind=="PROMO" }.state)
        assertEquals("QUEUED",db.outbox().first { it.kind=="SERVICE" }.state)
    }
    @Test fun approvalQueuesOnlyOptedInCustomers() {
        db.customer("+12025550124"); db.consent(customer,true,"JOIN"); db.draft("Sale","https://instagram.com/lamart")
        assertEquals(1,db.approve(db.drafts().single())); assertEquals(customer,db.outbox().single().phone)
    }
    @Test fun repeatedApprovalCannotSendTwice() {
        db.consent(customer,true,"JOIN"); db.draft("Sale","https://instagram.com/lamart"); val d=db.drafts().single()
        assertEquals(1,db.approve(d)); assertEquals(0,db.approve(d)); assertEquals(1,db.outbox().size)
    }
    @Test fun packetReplayIsDeduplicated() { assertFalse(db.seen("unique-packet")); assertTrue(db.seen("unique-packet")) }
    @Test fun onlyOneWorkerCanClaimMessage() { val id=db.enqueue(customer,"Hello","SERVICE"); assertTrue(db.claim(id)); assertFalse(db.claim(id)) }
    @Test fun allSmsPartsMustSucceed() {
        val id=db.enqueue(customer,"Hello","SERVICE"); db.submitting(id,2); db.sentPart(id,0,true)
        assertEquals("SUBMITTING",db.outbox().single().state); db.sentPart(id,1,true); assertEquals("SENT",db.outbox().single().state)
    }
    @Test fun failedPartRemainsFailed() {
        val id=db.enqueue(customer,"Hello","SERVICE"); db.submitting(id,2); db.sentPart(id,0,false); db.sentPart(id,1,true)
        assertEquals("FAILED",db.outbox().single().state)
    }
    @Test fun duplicateCallbackDoesNotCountTwice() {
        val id=db.enqueue(customer,"Hello","SERVICE"); db.submitting(id,2); db.sentPart(id,0,true); db.sentPart(id,0,true)
        assertEquals("SUBMITTING",db.outbox().single().state)
    }
    @Test fun rollbackDoesNotConsumePacketId() {
        val sql=db.writableDatabase; sql.beginTransaction(); db.seen("packet-before-crash"); sql.endTransaction()
        assertFalse(db.seen("packet-before-crash"))
    }
}
