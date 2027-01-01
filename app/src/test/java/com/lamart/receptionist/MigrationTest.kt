package com.lamart.receptionist

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class MigrationTest {
    @Test fun updateKeepsRequestsConsentAndFailedDelivery() {
        val c=RuntimeEnvironment.getApplication() as Context;c.deleteDatabase("lam.db")
        val path=c.getDatabasePath("lam.db");path.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path,null).use { db ->
            db.execSQL("CREATE TABLE customers(phone TEXT PRIMARY KEY,consent INTEGER NOT NULL DEFAULT 0,consentAt INTEGER NOT NULL DEFAULT 0,lastGreeting INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE tickets(id TEXT PRIMARY KEY,phone TEXT NOT NULL,body TEXT NOT NULL,at INTEGER NOT NULL,routed INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE outbox(id INTEGER PRIMARY KEY AUTOINCREMENT,phone TEXT NOT NULL,body TEXT NOT NULL,kind TEXT NOT NULL,state TEXT NOT NULL DEFAULT 'QUEUED',at INTEGER NOT NULL,parts INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("INSERT INTO customers VALUES('+12025550122',1,100,200)")
            db.execSQL("INSERT INTO tickets VALUES('AABB0011','+12025550122','Saved question',100,1)")
            db.execSQL("INSERT INTO outbox(phone,body,kind,state,at) VALUES('+12025550122','Thank you for texting LA Mart! old greeting','SERVICE','FAILED',100)")
            db.version=1
        }
        val db=Store(c)
        try {
            assertTrue(db.optedIn("+12025550122"));assertEquals("Saved question",db.tickets().single().body)
            assertFalse(db.tickets().single().delivered);assertEquals("FAILED",db.outbox().single().state)
            assertEquals("GREETING",db.outbox().single().kind);assertEquals("",db.outbox().single().detail)
            assertTrue(db.needsGreeting("+12025550122"))
        } finally { db.close() }
    }
    private fun versionTwoCustomers(): Context {
        val c=RuntimeEnvironment.getApplication() as Context;c.deleteDatabase("lam.db")
        val path=c.getDatabasePath("lam.db");path.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path,null).use { db ->
            db.execSQL("CREATE TABLE customers(phone TEXT PRIMARY KEY,consent INTEGER NOT NULL DEFAULT 0,consentAt INTEGER NOT NULL DEFAULT 0,lastGreeting INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("INSERT INTO customers VALUES('+12025550120',0,0,100)")
            db.execSQL("INSERT INTO customers VALUES('+12025550121',0,200,100)")
            db.execSQL("INSERT INTO customers VALUES('+12025550122',1,300,100)")
            db.version=2
        }
        return c
    }
    @Test fun upgradeEnrollsOldInquiryContactsAndPreservesOldOuts() {
        val db=Store(versionTwoCustomers())
        try {
            assertTrue(db.promotionEnabled("+12025550120"))
            assertFalse(db.promotionEnabled("+12025550121"))
            assertTrue(db.promotionEnabled("+12025550122"))
            assertEquals(3,db.customers().size)
            assertEquals(setOf("+12025550120","+12025550122"),db.subscribers().toSet())
        } finally { db.close() }
    }
    @Test fun upgradeDoesNotChangeHistoricalConsentOrTimestamps() {
        val db=Store(versionTwoCustomers())
        try {
            assertFalse(db.optedIn("+12025550120"));assertFalse(db.optedIn("+12025550121"));assertTrue(db.optedIn("+12025550122"))
            db.readableDatabase.rawQuery("SELECT consentAt FROM customers ORDER BY phone",null).use { c ->
                val values=mutableListOf<Long>();while(c.moveToNext()) values.add(c.getLong(0))
                assertEquals(listOf(0L,200L,300L),values)
            }
        } finally { db.close() }
    }

}
