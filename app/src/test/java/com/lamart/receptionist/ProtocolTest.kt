package com.lamart.receptionist

import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    private val key="0123456789abcdef0123456789abcdef"
    @Test fun usNumbersNormalize() { assertEquals("+12025550120",Rules.phone("(202) 555-0120")); assertEquals("+12025550121",Rules.phone("1-202-555-0121")) }
    @Test fun invalidNumbersAreRejected() { listOf("911","unknown","+44 123 123456789","+1abc2025550120").forEach { assertNull(Rules.phone(it)) } }
    @Test fun optInIsExplicit() { assertTrue(Rules.isOptIn(" join ")); listOf("yes","hello","JOIN please","START").forEach { assertFalse(Rules.isOptIn(it)) } }
    @Test fun stopVariantsUnsubscribe() { listOf("out"," OUT ","STOP","stopall","unsubscribe","cancel","end","quit","revoke","opt out").forEach { assertTrue(Rules.isStop(it)) }; assertFalse(Rules.isStop("Do not stop my order")) }
    @Test fun socialHostsAreExact() { listOf("https://www.facebook.com/lamart","https://instagram.com/lamart","https://vm.tiktok.com/abc").forEach { assertTrue(Rules.socialLink(it)) } }
    @Test fun unrelatedLinksAreRejected() { listOf("http://facebook.com/","https://facebook.com.evil.example/a","https://facebook.com@evil.example/a","javascript:alert(1)","https://www.instagram.com:8443/test").forEach { assertFalse(Rules.socialLink(it)) } }
    @Test fun multilingualRequestsRoundTrip() { val p=Protocol.packet("REQUEST","AABB0011","+12025550123","안녕하세요 • ¿Tiene arroz?\nhello|there"); assertEquals(p,Protocol.decode(key,Protocol.encode(key,p))) }
    @Test fun wrongPairingCodeFails() { assertNull(Protocol.decode("ffffffffffffffffffffffffffffffff",Protocol.encode(key,Protocol.packet("STATE","AVAILABLE")))) }
    @Test fun malformedEnvelopeFails() { listOf("", "LAM1|garbage", "LAM1|a|b|c|d|e", "LAM1|").forEach { assertNull(Protocol.decode(key,it)) } }
    @Test fun expiredCommandsFail() { val p=Protocol.packet("STATE","AVAILABLE"); assertNull(Protocol.decode(key,Protocol.encode(key,p),p.at+24*60*60_000+1)) }
    @Test fun futureCommandsFail() { val p=Protocol.packet("STATE","AVAILABLE"); assertNull(Protocol.decode(key,Protocol.encode(key,p),p.at-6*60_000)) }
    @Test fun shapeIsValidated() { assertNull(Protocol.decode(key,Protocol.encode(key,Protocol.packet("REPLY","missing body")))) }
    @Test fun newCodesAreValid() { repeat(10) { assertTrue(Protocol.validKey(Protocol.newKey())) } }
}
