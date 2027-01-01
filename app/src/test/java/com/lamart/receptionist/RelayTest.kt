package com.lamart.receptionist

import android.content.Context
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class RelayTest {
    private lateinit var relay: Relay
    private val main="+12025550120"
    private val employee="+12025550121"
    private val customer="+12025550122"
    private val key="0123456789abcdef0123456789abcdef"
    @Before fun setup() {
        val field=Store::class.java.getDeclaredField("instance");field.isAccessible=true
        (field.get(null) as? Store)?.close();field.set(null,null)
        val context=RuntimeEnvironment.getApplication() as Context
        context.deleteDatabase("lam.db");context.getSharedPreferences("config",Context.MODE_PRIVATE).edit().clear().commit()
        relay=Relay(context,{})
        relay.config.main=main;relay.config.employee=employee;relay.config.key=key;relay.config.enabled=true
    }
    @After fun cleanup() {
        val field=Store::class.java.getDeclaredField("instance");field.isAccessible=true
        (field.get(null) as? Store)?.close();field.set(null,null)
    }
    @Test fun customerInquiryAutomaticallySubscribesToOffers() {
        relay.receive(customer,"Is rice in stock?")
        assertTrue(relay.db.promotionEnabled(customer));assertFalse(relay.db.optedIn(customer))
        assertEquals(listOf(customer),relay.db.subscribers())
    }
    @Test fun outFollowedByServiceQuestionDoesNotResubscribe() {
        relay.receive(customer,"OUT");relay.receive(customer,"Are you open?")
        assertFalse(relay.db.promotionEnabled(customer));assertTrue(relay.db.subscribers().isEmpty())
        assertEquals(1,relay.db.customers().size);assertEquals(1,relay.db.tickets().size)
    }
    @Test fun pausedPhoneExplainsWhyThereIsNoGreeting() {
        relay.config.enabled=false;relay.receive(customer,"Rice please")
        assertTrue(relay.config.lastIncomingAt>0);assertTrue(relay.config.lastProblem.contains("Start"))
        assertTrue(relay.db.outbox().isEmpty());assertTrue(relay.db.tickets().isEmpty())
    }
    @Test fun customerGetsGreetingQueuedEvenWithoutEmployee() {
        relay.receive(customer,"Rice please")
        assertEquals(1,relay.db.tickets().size);assertFalse(relay.db.tickets().single().routed)
        assertEquals("GREETING",relay.db.outbox().single().kind)
    }
    @Test fun repeatedSmsBroadcastDoesNotDuplicateTheRequest() {
        relay.receive(customer,"Rice please","same-id");relay.receive(customer,"Rice please","same-id")
        assertEquals(1,relay.db.tickets().size);assertEquals(1,relay.db.outbox().size)
    }
    @Test fun availabilityAutomaticallyForwardsWaitingRequests() {
        relay.receive(customer,"Rice please")
        relay.receive(employee,Protocol.encode(key,Protocol.packet("STATE","AVAILABLE")))
        assertTrue(relay.db.tickets().single().routed)
        val request=relay.db.outbox().single { it.kind=="REQUEST" }
        assertEquals("Rice please",Protocol.decode(key,request.body)!!.fields[2])
    }
    @Test fun wrongConnectionShowsAnActionableProblem() {
        relay.receive(employee,Protocol.encode("ffffffffffffffffffffffffffffffff",Protocol.packet("PING","test")))
        assertTrue(relay.config.lastProblem.contains("connection code"));assertEquals(0L,relay.config.lastPeerAt)
        assertTrue(relay.db.outbox().isEmpty())
    }
    @Test fun ordinaryTextFromEmployeeExplainsHowToTest() {
        relay.receive(employee,"hello")
        assertTrue(relay.config.lastProblem.contains("third phone"));assertTrue(relay.db.tickets().isEmpty())
    }
    @Test fun pingRepliesWithSignedPong() {
        relay.receive(employee,Protocol.encode(key,Protocol.packet("PING","nonce")))
        val reply=relay.db.outbox().single();assertEquals("PONG",reply.kind)
        assertEquals("nonce",Protocol.decode(key,reply.body)!!.fields.single())
        assertTrue(relay.config.lastPeerAt>0)
    }
    @Test fun employeeConfirmsRequestAndDeduplicatesResends() {
        relay.config.role="EMPLOYEE"
        repeat(2) { relay.receive(main,Protocol.encode(key,Protocol.packet("REQUEST","AABB0011",customer,"Rice please"))) }
        assertEquals(1,relay.db.tickets().size);assertEquals(1,relay.db.history("AABB0011").size)
        assertEquals(2,relay.db.outbox().count { it.kind=="ACK" })
    }
    @Test fun requestConfirmationIsSavedOnMain() {
        relay.db.ticket(customer,"Rice please","AABB0011")
        relay.receive(employee,Protocol.encode(key,Protocol.packet("ACK","AABB0011")))
        assertTrue(relay.db.tickets().single().delivered)
    }
    @Test fun outCancelsOffersButKeepsTheCustomerRecord() {
        relay.db.consent(customer,true,"JOIN")
        relay.db.enqueue(customer,"Offer","PROMO")
        relay.receive(customer," out ")
        assertFalse(relay.db.optedIn(customer))
        assertEquals("CANCELLED",relay.db.outbox().single { it.kind=="PROMO" }.state)
        assertEquals(1,relay.db.customers().size)
        assertTrue(relay.db.tickets().isEmpty())
        relay.receive(customer,"Is the store open?")
        assertEquals(1,relay.db.tickets().size)
        assertFalse(relay.db.optedIn(customer))
    }
    @Test fun pendingGreetingDoesNotCreateAnotherGreeting() {
        relay.receive(customer,"Rice please");relay.receive(customer,"Also beans")
        assertEquals(2,relay.db.tickets().size);assertEquals(1,relay.db.outbox().count { it.kind=="GREETING" })
    }
    @Test fun failedGreetingDoesNotSuppressTheNextGreeting() {
        relay.receive(customer,"Rice please");relay.db.status(relay.db.outbox().single().id,"FAILED","No service")
        relay.receive(customer,"Are you there?")
        assertEquals(2,relay.db.outbox().count { it.kind=="GREETING" })
    }
}
