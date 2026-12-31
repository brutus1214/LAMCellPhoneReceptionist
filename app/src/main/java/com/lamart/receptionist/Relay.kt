package com.lamart.receptionist

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.work.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class Relay(private val context: Context) {
    val config = Config(context)
    val db = Store.shared(context)
    fun sendPacket(type: String, vararg fields: String) {
        check(Protocol.validKey(config.key)) { "Pair the phones first." }
        db.enqueue(if(config.role=="MAIN") config.employee else config.main, Protocol.encode(config.key,Protocol.packet(type,*fields)), type)
        SmsWork.kick(context)
    }
    fun receive(sender: String, body: String, transportId: String? = null) {
        if(!config.ready()) return
        val phone = Rules.phone(sender) ?: return
        if(transportId != null && db.seen("sms:$transportId")) return
        val paired = if(config.role=="MAIN") config.employee else config.main
        if(phone == paired) {
            val p = Protocol.decode(config.key,body) ?: return
            if(db.seen(p.id)) return
            when {
                config.role=="MAIN" && p.type=="STATE" && p.fields[0] in listOf("AVAILABLE","UNAVAILABLE") -> {
                    config.available=p.fields[0]=="AVAILABLE"; config.availableAt=System.currentTimeMillis(); routeWaiting()
                }
                config.role=="MAIN" && p.type=="REPLY" -> {
                    val ticket=db.getTicket(p.fields[0]) ?: return
                    if(p.fields[1].isBlank() || p.fields[1].length>1000) return
                    db.message(ticket.id,ticket.phone,p.fields[1],"Employee reply")
                    db.enqueue(ticket.phone,"LA Mart: ${p.fields[1]}","SERVICE")
                    note("Employee reply queued", "Request ${ticket.id}")
                }
                config.role=="MAIN" && p.type=="PROMO" -> {
                    if(!Rules.socialLink(p.fields[1]) || p.fields[0].isBlank() || p.fields[0].length>200) return
                    db.draft(p.fields[0],p.fields[1]); note("Promotion ready for review","Open the app to approve the customer list.")
                }
                config.role=="EMPLOYEE" && p.type=="REQUEST" -> {
                    if(!p.fields[0].matches(Regex("[A-F0-9]{8}")) || Rules.phone(p.fields[1])==null || p.fields[2].length>10000) return
                    db.ticket(p.fields[1],p.fields[2],p.fields[0]); db.message(p.fields[0],p.fields[1],p.fields[2],"Customer")
                    note("Customer request ${p.fields[0]}",p.fields[2].take(100))
                }
            }
        } else if(config.role=="MAIN" && phone != config.main && !body.startsWith("LAM1|")) {
            db.customer(phone)
            when {
                Rules.isStop(body) -> { db.consent(phone,false,body); db.enqueue(phone,"LA Mart: You are unsubscribed from promotional texts. We can still respond when you contact us for service.","CONSENT") }
                Rules.isOptIn(body) -> { db.consent(phone,true,body); db.enqueue(phone,"LA Mart: You opted in to promotional texts and social links. Frequency varies. Msg & data rates may apply. Reply STOP to unsubscribe or HELP for assistance.","CONSENT") }
                Rules.command(body)=="HELP" -> db.enqueue(phone,"LA Mart: Text your question here for employee assistance. JOIN opts in to optional promotions. STOP unsubscribes from promotions.","SERVICE")
                body.isNotBlank() -> {
                    val ticket=db.ticket(phone,body)
                    db.message(ticket,phone,body,"Customer")
                    if(db.needsGreeting(phone)) {
                        db.enqueue(phone,"Thank you for texting LA Mart! Your message has been saved as #$ticket. An employee will reply here. Optional promotions/social links: reply JOIN. Frequency varies; msg & data rates may apply. STOP opts out; HELP for help.","SERVICE")
                        db.greeted(phone)
                    }
                    routeWaiting(); note("Customer request $ticket",body.take(100))
                }
            }
        }
        SmsWork.kick(context)
    }
    fun routeWaiting() {
        if(config.role!="MAIN" || !config.employeeReady()) return
        db.tickets().filter { !it.routed }.reversed().forEach {
            sendPacket("REQUEST",it.id,it.phone,it.body.take(10000)); db.routed(it.id)
        }
    }
    fun reply(ticket: Ticket, text: String) {
        require(text.isNotBlank() && text.length<=1000)
        if(config.role=="EMPLOYEE") sendPacket("REPLY",ticket.id,text)
        else { db.enqueue(ticket.phone,"LA Mart: $text","SERVICE"); SmsWork.kick(context) }
        db.message(ticket.id,ticket.phone,text,if(config.role=="MAIN") "Main phone reply" else "Reply sent to main queue")
    }
    fun availability(yes: Boolean) {
        config.available=yes; config.availableAt=System.currentTimeMillis()
        sendPacket("STATE",if(yes) "AVAILABLE" else "UNAVAILABLE")
    }
    fun note(title: String, text: String) {
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return
        val nm=context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("requests","Customer requests",NotificationManager.IMPORTANCE_DEFAULT))
        val intent=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify((System.currentTimeMillis()%Int.MAX_VALUE).toInt(),android.app.Notification.Builder(context,"requests").setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle(title).setContentText(text).setContentIntent(intent).setAutoCancel(true).setVisibility(android.app.Notification.VISIBILITY_PRIVATE).build())
    }
}

class IncomingSms: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action!=Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts=Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if(parts.isEmpty()) return
        val sender=parts.first().originatingAddress ?: return
        if(parts.any { it.originatingAddress!=sender }) return
        val body=parts.joinToString("") { it.messageBody.orEmpty() }
        // Android delivers all segments of a reassembled multipart SMS in one broadcast.
        val pending=goAsync()
        executor.execute {
            try { synchronized(lock) {
                val relay=Relay(context)
                val transportId=java.security.MessageDigest.getInstance("SHA-256").digest("$sender|${parts.first().timestampMillis}|$body".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
                val db=relay.db.writableDatabase
                db.beginTransaction()
                try { relay.receive(sender,body,transportId); db.setTransactionSuccessful() } finally { db.endTransaction() }
            } }
            catch(e: Exception) { Relay(context).note("Message processing needs attention","Open LAM Receptionist and check permissions and setup.") }
            finally { pending.finish() }
        }
    }
    companion object { val lock=Any(); private val executor=Executors.newSingleThreadExecutor() }
}

class SentSms: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action!="com.lamart.receptionist.SENT") return
        Store.shared(context).sentPart(intent.getLongExtra("id",-1),intent.getIntExtra("part",-1),resultCode==Activity.RESULT_OK)
    }
}
class SmsWork(context: Context, params: WorkerParameters): Worker(context,params) {
    override fun doWork(): Result {
        val c=Config(applicationContext); val db=Store.shared(applicationContext)
        if(!c.ready()) return Result.success()
        if(applicationContext.checkSelfPermission(Manifest.permission.SEND_SMS)!=PackageManager.PERMISSION_GRANTED) return Result.failure()
        repeat(5) {
            val row=db.next() ?: return Result.success()
            if(row.kind=="PROMO" && !db.optedIn(row.phone)) { db.status(row.id,"CANCELLED"); return@repeat }
            try {
                val sms=if(Build.VERSION.SDK_INT>=31) applicationContext.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
                val parts=sms.divideMessage(row.body)
                val sent=ArrayList<PendingIntent>()
                parts.forEachIndexed { index,_ ->
                    val intent=Intent(applicationContext,SentSms::class.java).setAction("com.lamart.receptionist.SENT").setData(android.net.Uri.parse("lam-sent://${row.id}/$index")).putExtra("id",row.id).putExtra("part",index)
                    sent.add(PendingIntent.getBroadcast(applicationContext,0,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
                synchronized(IncomingSms.lock) {
                    if(!c.ready()) return Result.success()
                    if(row.kind=="PROMO" && !db.optedIn(row.phone)) { db.status(row.id,"CANCELLED") }
                    else if(db.claim(row.id)) {
                        db.submitting(row.id,parts.size)
                        sms.sendMultipartTextMessage(row.phone,null,parts,sent,null)
                    }
                }
            } catch(e: Exception) { db.status(row.id,"FAILED") }
            Thread.sleep(1500) // Deliberate pacing; the carrier still controls SMS rate limits.
        }
        if(db.next()!=null) kick(applicationContext)
        return Result.success()
    }
    companion object {
        fun kick(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("lam-outbox",ExistingWorkPolicy.APPEND_OR_REPLACE,OneTimeWorkRequestBuilder<SmsWork>().build())
        }
        fun watchdog(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("lam-outbox-watchdog",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<SmsWork>(15,TimeUnit.MINUTES).build())
        }
    }
}
