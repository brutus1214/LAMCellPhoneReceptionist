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

class Relay(private val context: Context, private val wakeQueue: (Context)->Unit = { SmsWork.kick(it) }) {
    val config = Config(context)
    val db = Store.shared(context)
    fun sendPacket(type: String, vararg fields: String) {
        check(Protocol.validKey(config.key)) { "Pair the phones first." }
        db.enqueue(if(config.role=="MAIN") config.employee else config.main, Protocol.encode(config.key,Protocol.packet(type,*fields)), type)
        wakeQueue(context)
    }
    fun receive(sender: String, body: String, transportId: String? = null) {
        config.lastIncomingAt=System.currentTimeMillis()
        if(!config.ready()) {
            config.lastProblem=if(!config.configured()) "Finish connecting this phone, then tap Start." else "Receptionist is stopped. Tap Start to answer new SMS."
            return
        }
        if(body.trim().startsWith(Pairing.PREFIX)) return
        val phone = Rules.phone(sender) ?: return
        if(transportId != null && db.seen("sms:$transportId")) return
        val paired = if(config.role=="MAIN") config.employee else config.main
        if(phone == paired) {
            val p = Protocol.decode(config.key,body) ?: run {
                config.lastProblem=if(body.startsWith("LAM1|")) "The connection code or phone clock does not match. Update and reconnect both phones and use automatic date/time."
                    else "Text received from the paired phone. Use Test connection here; send a customer test from a third phone."
                return
            }
            config.lastPeerAt=System.currentTimeMillis()
            config.lastProblem=""
            if(db.seen(p.id)) return
            when {
                p.type=="PING" -> {
                    sendPacket("PONG",p.fields[0])
                    if(config.role=="EMPLOYEE") sendPacket("STATE",if(config.employeeReady()) "AVAILABLE" else "UNAVAILABLE")
                }
                p.type=="PONG" -> {
                    if(p.fields[0]==config.checkId) config.checkAt=0
                }
                config.role=="MAIN" && p.type=="ACK" -> db.delivered(p.fields[0])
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
                    if(db.getTicket(p.fields[0])==null) {
                        db.ticket(p.fields[1],p.fields[2],p.fields[0]); db.message(p.fields[0],p.fields[1],p.fields[2],"Customer")
                        note("Customer request ${p.fields[0]}",p.fields[2].take(100))
                    }
                    sendPacket("ACK",p.fields[0])
                }
            }
        } else if(config.role=="MAIN" && phone != config.main && !body.startsWith("LAM1|")) {
            config.lastProblem=""
            db.customer(phone)
            when {
                Rules.isStop(body) -> { db.consent(phone,false,body); db.enqueue(phone,"LA Mart: You are unsubscribed from promotional texts. We can still respond when you contact us for service.","CONSENT") }
                Rules.isOptIn(body) -> { db.consent(phone,true,body); db.enqueue(phone,"LA Mart: You opted in to promotional texts and social links. Frequency varies. Msg & data rates may apply. Reply STOP to unsubscribe or HELP for assistance.","CONSENT") }
                Rules.command(body)=="HELP" -> db.enqueue(phone,"LA Mart: Text your question here for employee assistance. JOIN opts in to optional promotions. STOP unsubscribes from promotions.","SERVICE")
                body.isNotBlank() -> {
                    val ticket=db.ticket(phone,body)
                    db.message(ticket,phone,body,"Customer")
                    if(db.needsGreeting(phone)) {
                        db.enqueue(phone,"Thank you for texting LA Mart! Your message has been saved as #$ticket. An employee will reply here. Optional promotions/social links: reply JOIN. Frequency varies; msg & data rates may apply. STOP opts out; HELP for help.","GREETING")
                    }
                    routeWaiting(); note("Customer request $ticket",body.take(100))
                }
            }
        }
        wakeQueue(context)
    }
    fun checkConnection() {
        check(config.ready()) { "Tap Start before checking the connection." }
        config.checkId=java.util.UUID.randomUUID().toString()
        config.checkAt=System.currentTimeMillis()
        config.lastProblem=""
        sendPacket("PING",config.checkId)
        UiEvents.changed(context)
    }
    fun resendRequest(ticket: Ticket) {
        check(config.role=="MAIN" && config.ready())
        sendPacket("REQUEST",ticket.id,ticket.phone,ticket.body.take(10000))
        db.routed(ticket.id)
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
        else { db.enqueue(ticket.phone,"LA Mart: $text","SERVICE"); wakeQueue(context) }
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
            catch(e: Exception) {
                Config(context).lastProblem="Incoming SMS could not be processed. Open Check my phone."
                Relay(context).note("Check my phone","An incoming message needs attention.")
            }
            finally { UiEvents.changed(context); pending.finish() }
        }
    }
    companion object { val lock=Any(); private val executor=Executors.newSingleThreadExecutor() }
}

class SentSms: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action!="com.lamart.receptionist.SENT") return
        val db=Store.shared(context)
        val id=intent.getLongExtra("id",-1)
        val reason=SmsFailures.describe(resultCode,intent.getBooleanExtra("noDefault",false))
        db.sentPart(id,intent.getIntExtra("part",-1),resultCode==Activity.RESULT_OK,reason)
        if(reason.isNotEmpty()) Config(context).lastProblem=reason
        db.outgoing(id)?.let { if(it.state=="SENT" && it.kind=="GREETING") db.greeted(it.phone) }
        UiEvents.changed(context)
    }
}
class SmsWork(context: Context, params: WorkerParameters): Worker(context,params) {
    override fun doWork(): Result {
        val c=Config(applicationContext); val db=Store.shared(applicationContext)
        if(!c.ready()) return Result.success()
        if(applicationContext.checkSelfPermission(Manifest.permission.SEND_SMS)!=PackageManager.PERMISSION_GRANTED) {
            c.lastProblem="SMS permission is missing. Tap Allow SMS access."; UiEvents.changed(applicationContext); return Result.failure()
        }
        repeat(5) {
            val row=db.next() ?: return Result.success()
            if(row.kind=="PROMO" && !db.optedIn(row.phone)) { db.status(row.id,"CANCELLED"); return@repeat }
            try {
                val sms=PhoneChecks.manager(applicationContext)
                val parts=sms.divideMessage(row.body)
                val sent=ArrayList<PendingIntent>()
                parts.forEachIndexed { index,_ ->
                    val intent=Intent(applicationContext,SentSms::class.java).setAction("com.lamart.receptionist.SENT").setData(android.net.Uri.parse("lam-sent://${row.id}/$index")).putExtra("id",row.id).putExtra("part",index)
                    sent.add(PendingIntent.getBroadcast(applicationContext,0,intent,(if(Build.VERSION.SDK_INT>=31) PendingIntent.FLAG_MUTABLE else 0) or PendingIntent.FLAG_UPDATE_CURRENT))
                }
                synchronized(IncomingSms.lock) {
                    if(!c.ready()) return Result.success()
                    if(row.kind=="PROMO" && !db.optedIn(row.phone)) { db.status(row.id,"CANCELLED") }
                    else if(db.claim(row.id)) {
                        db.submitting(row.id,parts.size)
                        if(parts.size==1) sms.sendTextMessage(row.phone,null,parts[0],sent[0],null)
                        else sms.sendMultipartTextMessage(row.phone,null,parts,sent,null)
                    }
                }
            } catch(e: Exception) {
                val reason=SmsFailures.exception(e); db.status(row.id,"FAILED",reason); c.lastProblem=reason
            }
            UiEvents.changed(applicationContext)
            Thread.sleep(1500) // Deliberate pacing; the carrier still controls SMS rate limits.
        }
        if(db.next()!=null) kick(applicationContext)
        return Result.success()
    }
    companion object {
        fun kick(context: Context) {
            val builder=OneTimeWorkRequestBuilder<SmsWork>()
            if(Build.VERSION.SDK_INT>=31) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(context).enqueueUniqueWork("lam-outbox",ExistingWorkPolicy.APPEND_OR_REPLACE,builder.build())
        }
        fun watchdog(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("lam-outbox-watchdog",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<SmsWork>(15,TimeUnit.MINUTES).build())
        }
    }
}
