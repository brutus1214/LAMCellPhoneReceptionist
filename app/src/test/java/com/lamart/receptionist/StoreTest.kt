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
    @Test fun newCustomersAreSubscribedWithoutInventingConsent() {
        db.customer(customer);assertTrue(db.promotionEnabled(customer));assertEquals(listOf(customer),db.subscribers());assertFalse(db.optedIn(customer))
    }
    @Test fun stopCancelsPendingPromotionOnly() {
        db.consent(customer,true,"JOIN"); db.enqueue(customer,"offer","PROMO"); db.enqueue(customer,"answer","SERVICE")
        db.consent(customer,false,"STOP")
        assertEquals("CANCELLED",db.outbox().first { it.kind=="PROMO" }.state)
        assertEquals("QUEUED",db.outbox().first { it.kind=="SERVICE" }.state)
    }
    @Test fun approvalIncludesAutomaticSubscribersButExcludesOptOuts() {
        val automatic="+12025550124";val optedOut="+12025550125"
        db.customer(automatic);db.consent(customer,true,"JOIN");db.consent(optedOut,false,"OUT")
        db.draft("Sale","https://instagram.com/lamart")
        assertEquals(2,db.approve(db.drafts().single()))
        assertEquals(setOf(customer,automatic),db.outbox().map { it.phone }.toSet())
        assertFalse(db.optedIn(automatic))
    }
    @Test fun savingExistingCustomerDoesNotReverseOut() {
        db.customer(customer);db.consent(customer,false,"OUT");db.customer(customer)
        assertFalse(db.promotionEnabled(customer));assertEquals(1,db.customers().size)
    }
    @Test fun joinCanExplicitlyResubscribeAfterOut() {
        db.consent(customer,false,"OUT");db.consent(customer,true,"JOIN")
        assertTrue(db.promotionEnabled(customer));assertTrue(db.optedIn(customer))
    }
    @Test fun automaticSubscriptionCreatesNoConsentEvidence() {
        db.customer(customer)
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM consent_events",null).use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
    }
    @Test fun exportDistinguishesAutomaticSubscriptionFromConsent() {
        db.customer(customer)
        assertTrue(db.customerCsv().contains("ON,NOT_RECORDED,0"))
        db.consent(customer,false,"OUT")
        assertTrue(db.customerCsv().contains("OFF,NOT_RECORDED,"))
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
