package com.lamart.receptionist

import org.junit.Assert.*
import org.junit.Test

class ConnectionTest {
    private val key="0123456789abcdef0123456789abcdef"
    @Test fun oneCodeRestoresBothNumbersAndTheSecret() {
        val details=ConnectionDetails("+12025550120","+12025550121",key)
        assertEquals(details,Pairing.decode(Pairing.encode(details.main,details.employee,details.key)))
    }
    @Test fun pastedCodeCanHaveSurroundingWhitespace() {
        assertNotNull(Pairing.decode("\n"+Pairing.encode("+12025550120","+12025550121",key)+"  "))
    }
    @Test fun malformedCodeIsRejected() { listOf("", "hello", "LAMSETUP1:not-base64", "LAMSETUP1:").forEach { assertNull(Pairing.decode(it)) } }
    @Test fun connectionMessagesRoundTrip() {
        listOf("PING","PONG","ACK").forEach {
            val p=Protocol.packet(it,"nonce");assertEquals(p,Protocol.decode(key,Protocol.encode(key,p)))
        }
    }
    @Test fun noDefaultSimIsExplained() { assertTrue(SmsFailures.describe(1,true).contains("default SIM")) }
    @Test fun radioOffAndNoServiceAreDistinct() {
        assertTrue(SmsFailures.describe(2).contains("airplane"));assertTrue(SmsFailures.describe(4).contains("No mobile service"))
    }
    @Test fun permissionErrorIsActionable() { assertTrue(SmsFailures.exception(SecurityException()).contains("SMS permission")) }
}
