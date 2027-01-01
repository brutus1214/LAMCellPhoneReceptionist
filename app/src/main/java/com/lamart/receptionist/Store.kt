package com.lamart.receptionist

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

class Config(context: Context) {
    private val p = context.getSharedPreferences("config", Context.MODE_PRIVATE)
    var role: String get() = p.getString("role", "MAIN")!!; set(v) { p.edit().putString("role", v).commit() }
    var main: String get() = p.getString("main", "")!!; set(v) { p.edit().putString("main", v).commit() }
    var employee: String get() = p.getString("employee", "")!!; set(v) { p.edit().putString("employee", v).commit() }
    var key: String get() = p.getString("key", "")!!; set(v) { p.edit().putString("key", v).commit() }
    var enabled: Boolean get() = p.getBoolean("enabled", false); set(v) { p.edit().putBoolean("enabled", v).commit() }
    var available: Boolean get() = p.getBoolean("available", false); set(v) { p.edit().putBoolean("available", v).commit() }
    var availableAt: Long get() = p.getLong("availableAt", 0); set(v) { p.edit().putLong("availableAt", v).commit() }
    var lastIncomingAt: Long get() = p.getLong("lastIncomingAt", 0); set(v) { p.edit().putLong("lastIncomingAt", v).apply() }
    var lastProblem: String get() = p.getString("lastProblem", "")!!; set(v) { p.edit().putString("lastProblem", v).apply() }
    var lastPeerAt: Long get() = p.getLong("lastPeerAt", 0); set(v) { p.edit().putLong("lastPeerAt", v).apply() }
    var checkId: String get() = p.getString("checkId", "")!!; set(v) { p.edit().putString("checkId", v).apply() }
    var checkAt: Long get() = p.getLong("checkAt", 0); set(v) { p.edit().putLong("checkAt", v).apply() }
    fun configured() = Protocol.validKey(key) && Rules.phone(main)!=null && Rules.phone(employee)!=null && main!=employee
    fun ready() = enabled && configured()
    fun employeeReady() = available && System.currentTimeMillis() - availableAt < 12 * 60 * 60_000
}

data class Ticket(val id: String, val phone: String, val body: String, val at: Long, val routed: Boolean, val delivered: Boolean=false)
data class Draft(val id: Long, val title: String, val link: String)
data class Outgoing(val id: Long, val phone: String, val body: String, val kind: String, val state: String, val detail: String="")
class Store(context: Context): SQLiteOpenHelper(context, "lam.db", null, 3) {
    companion object {
        @Volatile private var instance: Store?=null
        fun shared(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance=it }
        }
    }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE customers(phone TEXT PRIMARY KEY, consent INTEGER NOT NULL DEFAULT 0, consentAt INTEGER NOT NULL DEFAULT 0, lastGreeting INTEGER NOT NULL DEFAULT 0, promoEnabled INTEGER NOT NULL DEFAULT 1)")
        db.execSQL("CREATE TABLE consent_events(id INTEGER PRIMARY KEY AUTOINCREMENT, phone TEXT NOT NULL, optedIn INTEGER NOT NULL, at INTEGER NOT NULL, evidence TEXT NOT NULL)")
        db.execSQL("CREATE TABLE tickets(id TEXT PRIMARY KEY, phone TEXT NOT NULL, body TEXT NOT NULL, at INTEGER NOT NULL, routed INTEGER NOT NULL DEFAULT 0, delivered INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, ticket TEXT, phone TEXT NOT NULL, body TEXT NOT NULL, direction TEXT NOT NULL, at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE seen(id TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE drafts(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, link TEXT NOT NULL, approved INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE outbox(id INTEGER PRIMARY KEY AUTOINCREMENT, phone TEXT NOT NULL, body TEXT NOT NULL, kind TEXT NOT NULL, state TEXT NOT NULL DEFAULT 'QUEUED', at INTEGER NOT NULL, parts INTEGER NOT NULL DEFAULT 0, detail TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE sentparts(outbox INTEGER NOT NULL, part INTEGER NOT NULL, result INTEGER NOT NULL, PRIMARY KEY(outbox,part))")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if(old<2) {
            db.execSQL("ALTER TABLE tickets ADD COLUMN delivered INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE outbox ADD COLUMN detail TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE customers SET lastGreeting=0 WHERE phone IN (SELECT phone FROM outbox WHERE state='FAILED' AND body LIKE 'Thank you for texting LA Mart!%')")
            db.execSQL("UPDATE outbox SET kind='GREETING' WHERE kind='SERVICE' AND body LIKE 'Thank you for texting LA Mart!%'")
        }
        if(old<3) {
            db.execSQL("ALTER TABLE customers ADD COLUMN promoEnabled INTEGER NOT NULL DEFAULT 1")
            // Existing explicit opt-outs stay off; inquiry-only contacts are enrolled automatically.
            // Do not change consent or consentAt: automatic subscription is not recorded consent.
            db.execSQL("UPDATE customers SET promoEnabled=0 WHERE consent=0 AND consentAt>0")
        }
    }
    fun customer(phone: String) { writableDatabase.execSQL("INSERT OR IGNORE INTO customers(phone) VALUES(?)", arrayOf<Any?>(phone)) }
    fun consent(phone: String, yes: Boolean, evidence: String) {
        customer(phone)
        writableDatabase.execSQL("UPDATE customers SET consent=?,consentAt=?,promoEnabled=? WHERE phone=?", arrayOf<Any?>(if(yes) 1 else 0, System.currentTimeMillis(), if(yes) 1 else 0, phone))
        writableDatabase.execSQL("INSERT INTO consent_events(phone,optedIn,at,evidence) VALUES(?,?,?,?)", arrayOf<Any?>(phone, if(yes) 1 else 0, System.currentTimeMillis(), evidence))
        if (!yes) writableDatabase.execSQL("UPDATE outbox SET state='CANCELLED' WHERE phone=? AND kind='PROMO' AND state='QUEUED'", arrayOf<Any?>(phone))
    }
    fun optedIn(phone: String): Boolean = readableDatabase.rawQuery("SELECT consent FROM customers WHERE phone=?", arrayOf(phone)).use { it.moveToFirst() && it.getInt(0) == 1 }
    fun promotionEnabled(phone: String): Boolean = readableDatabase.rawQuery("SELECT promoEnabled FROM customers WHERE phone=?",arrayOf(phone)).use { it.moveToFirst() && it.getInt(0)==1 }
    fun subscribers(): List<String> = readableDatabase.rawQuery("SELECT phone FROM customers WHERE promoEnabled=1 ORDER BY phone", null).use { c -> buildList { while(c.moveToNext()) add(c.getString(0)) } }
    fun customers(): List<String> = readableDatabase.rawQuery("SELECT phone,promoEnabled,consent FROM customers ORDER BY phone",null).use { c ->
        buildList { while(c.moveToNext()) {
            val state=if(c.getInt(1)==0) "Promotions: OFF" else if(c.getInt(2)==1) "Promotions: ON (JOIN)" else "Promotions: ON (automatic)"
            add("${c.getString(0)}  •  $state")
        } }
    }
    fun greetingPending(phone: String): Boolean = readableDatabase.rawQuery("SELECT 1 FROM outbox WHERE phone=? AND kind='GREETING' AND state IN ('QUEUED','SUBMITTING') LIMIT 1",arrayOf(phone)).use { it.moveToFirst() }
    fun needsGreeting(phone: String): Boolean = !greetingPending(phone) && readableDatabase.rawQuery("SELECT lastGreeting FROM customers WHERE phone=?", arrayOf(phone)).use { !it.moveToFirst() || System.currentTimeMillis()-it.getLong(0)>24*60*60_000 }
    fun greeted(phone: String) { writableDatabase.execSQL("UPDATE customers SET lastGreeting=? WHERE phone=?", arrayOf<Any?>(System.currentTimeMillis(), phone)) }
    fun seen(id: String): Boolean = writableDatabase.insertWithOnConflict("seen", null, ContentValues().apply { put("id",id) }, SQLiteDatabase.CONFLICT_IGNORE) == -1L
    fun ticket(phone: String, body: String, id: String? = null): String {
        while(true) {
            val reference=id ?: UUID.randomUUID().toString().take(8).uppercase()
            val row=writableDatabase.insertWithOnConflict("tickets",null,ContentValues().apply {
                put("id",reference); put("phone",phone); put("body",body); put("at",System.currentTimeMillis())
            },SQLiteDatabase.CONFLICT_IGNORE)
            if(row!=-1L || id!=null) return reference
        }
    }
    fun customerCsv(): String = readableDatabase.rawQuery("SELECT phone,promoEnabled,consent,consentAt FROM customers ORDER BY phone",null).use { c ->
        buildString {
            append("phone,promotional_subscription,explicit_marketing_consent,consent_timestamp_ms\r\n")
            while(c.moveToNext()) append("\"${c.getString(0)}\",${if(c.getInt(1)==1) "ON" else "OFF"},${if(c.getInt(2)==1) "YES" else "NOT_RECORDED"},${c.getLong(3)}\r\n")
        }
    }
    fun tickets(): List<Ticket> = readableDatabase.rawQuery("SELECT id,phone,body,at,routed,delivered FROM tickets ORDER BY at DESC", null).use { c -> buildList { while(c.moveToNext()) add(Ticket(c.getString(0),c.getString(1),c.getString(2),c.getLong(3),c.getInt(4)==1,c.getInt(5)==1)) } }
    fun getTicket(id: String) = tickets().firstOrNull { it.id == id }
    fun routed(id: String) { writableDatabase.execSQL("UPDATE tickets SET routed=1 WHERE id=?", arrayOf<Any?>(id)) }
    fun delivered(id: String) { writableDatabase.execSQL("UPDATE tickets SET delivered=1 WHERE id=?",arrayOf<Any?>(id)) }
    fun message(ticket: String?, phone: String, body: String, direction: String) { writableDatabase.execSQL("INSERT INTO messages(ticket,phone,body,direction,at) VALUES(?,?,?,?,?)", arrayOf<Any?>(ticket,phone,body,direction,System.currentTimeMillis())) }
    fun history(ticket: String): List<String> = readableDatabase.rawQuery("SELECT direction,body FROM messages WHERE ticket=? ORDER BY id", arrayOf(ticket)).use { c -> buildList { while(c.moveToNext()) add("${c.getString(0)}: ${c.getString(1)}") } }
    fun draft(title: String, link: String) { writableDatabase.execSQL("INSERT INTO drafts(title,link) VALUES(?,?)", arrayOf<Any?>(title,link)) }
    fun drafts(): List<Draft> = readableDatabase.rawQuery("SELECT id,title,link FROM drafts WHERE approved=0 ORDER BY id DESC",null).use { c -> buildList { while(c.moveToNext()) add(Draft(c.getLong(0),c.getString(1),c.getString(2))) } }
    fun approve(draft: Draft): Int {
        val db = writableDatabase; db.beginTransaction()
        try {
            val changed = db.compileStatement("UPDATE drafts SET approved=1 WHERE id=? AND approved=0").run { bindLong(1,draft.id); executeUpdateDelete() }
            if(changed == 0) return 0
            val phones = subscribers()
            phones.forEach { enqueue(it,"LA Mart: ${draft.title}\n${draft.link}\nReply OUT or STOP to unsubscribe.","PROMO") }
            db.setTransactionSuccessful(); return phones.size
        } finally { db.endTransaction() }
    }
    fun enqueue(phone: String, body: String, kind: String): Long = writableDatabase.insertOrThrow("outbox",null,ContentValues().apply { put("phone",phone); put("body",body); put("kind",kind); put("at",System.currentTimeMillis()) })
    fun outbox(): List<Outgoing> = readableDatabase.rawQuery("SELECT id,phone,body,kind,state,detail FROM outbox ORDER BY id DESC LIMIT 300",null).use { c -> buildList { while(c.moveToNext()) add(Outgoing(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5))) } }
    fun outgoing(id: Long): Outgoing? = readableDatabase.rawQuery("SELECT id,phone,body,kind,state,detail FROM outbox WHERE id=?",arrayOf(id.toString())).use { c -> if(c.moveToFirst()) Outgoing(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5)) else null }
    fun next(): Outgoing? = readableDatabase.rawQuery("SELECT id,phone,body,kind,state,detail FROM outbox WHERE state='QUEUED' ORDER BY id LIMIT 1",null).use { c -> if(c.moveToFirst()) Outgoing(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5)) else null }
    fun status(id: Long, state: String, detail: String="") { writableDatabase.execSQL("UPDATE outbox SET state=?,detail=? WHERE id=?", arrayOf<Any?>(state,detail,id)) }
    fun claim(id: Long): Boolean = writableDatabase.compileStatement("UPDATE outbox SET state='SUBMITTING' WHERE id=? AND state='QUEUED'").run { bindLong(1,id); executeUpdateDelete()==1 }
    fun submitting(id: Long, parts: Int) { writableDatabase.execSQL("UPDATE outbox SET state='SUBMITTING',parts=? WHERE id=?",arrayOf<Any?>(parts,id)) }
    fun sentPart(id: Long, part: Int, success: Boolean, detail: String="") {
        if(!success) writableDatabase.execSQL("UPDATE outbox SET detail=? WHERE id=?",arrayOf<Any?>(detail,id))
        writableDatabase.execSQL("INSERT OR IGNORE INTO sentparts(outbox,part,result) VALUES(?,?,?)", arrayOf<Any?>(id,part,if(success) 1 else 0))
        writableDatabase.execSQL("UPDATE outbox SET state=CASE WHEN EXISTS(SELECT 1 FROM sentparts WHERE outbox=? AND result=0) THEN 'FAILED' WHEN (SELECT COUNT(*) FROM sentparts WHERE outbox=?)=parts THEN 'SENT' ELSE state END WHERE id=?",arrayOf<Any?>(id,id,id))
    }
}
