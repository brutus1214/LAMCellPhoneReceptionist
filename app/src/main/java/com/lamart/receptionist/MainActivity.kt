package com.lamart.receptionist

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.*
import java.text.DateFormat
import java.util.Date

class MainActivity: Activity() {
    private lateinit var relay: Relay
    private lateinit var page: LinearLayout
    private var screen="Messages"
    private var pendingStart=false
    private var pendingExport: String?=null
    private var selectedTicket: Ticket?=null
    private var statusView: TextView?=null
    private var requestList: LinearLayout?=null
    private val ink=Color.rgb(18,60,67)
    private val teal=Color.rgb(20,125,112)
    private val handler=Handler(Looper.getMainLooper())
    private var observing=false
    private val updates=object: BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { refreshHome() } }
    private val clock=object: Runnable { override fun run() { refreshStatus(); handler.postDelayed(this,1500) } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        relay=Relay(this)
        pendingExport=state?.getString("export")
        pendingStart=state?.getBoolean("pendingStart") ?: false
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if(!relay.config.configured()) screen="Choose"
        SmsWork.watchdog(this)
        draw()
    }
    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state); state.putString("export",pendingExport); state.putBoolean("pendingStart",pendingStart)
    }
    override fun onResume() {
        super.onResume()
        androidx.core.content.ContextCompat.registerReceiver(this,updates,IntentFilter(UiEvents.CHANGED),androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        observing=true;handler.post(clock)
        if(relay.config.ready()) SmsWork.kick(this)
        refreshHome()
    }
    override fun onPause() {
        if(observing) { unregisterReceiver(updates);observing=false }
        handler.removeCallbacks(clock);super.onPause()
    }
    private fun px(v: Int)=(v*resources.displayMetrics.density).toInt()
    private fun label(text: String,size: Float=16f,parent: LinearLayout=page): TextView=TextView(this).apply {
        this.text=text;textSize=size;setTextColor(ink);setPadding(0,px(7),0,px(7));parent.addView(this)
    }
    private fun button(text: String,primary: Boolean=false,parent: LinearLayout=page,action: ()->Unit): Button=Button(this).apply {
        this.text=text;isAllCaps=false;textSize=16f;minHeight=px(52)
        setTextColor(if(primary) Color.WHITE else ink)
        background=GradientDrawable().apply { cornerRadius=px(12).toFloat();setColor(if(primary) teal else Color.WHITE); if(!primary) setStroke(px(1),Color.rgb(210,222,222)) }
        parent.addView(this,LinearLayout.LayoutParams(-1,-2).apply { topMargin=px(8);bottomMargin=px(4) })
        setOnClickListener { safe(action) }
    }
    private fun field(title: String,value: String="",limit: Int=1000,phone: Boolean=false): EditText {
        label(title,14f).setTypeface(null,Typeface.BOLD)
        return EditText(this).apply {
            setText(value);textSize=18f;minHeight=px(50);setPadding(px(10),px(8),px(10),px(8))
            filters=arrayOf(InputFilter.LengthFilter(limit));inputType=if(phone) InputType.TYPE_CLASS_PHONE else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            page.addView(this,LinearLayout.LayoutParams(-1,-2))
        }
    }
    private fun safe(action: ()->Unit) { try { action() } catch(e: Exception) { alert("Please check",e.message ?: "Please try again.") } }
    private fun alert(title: String,text: String) { AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("OK",null).show() }
    private fun go(destination: String) { screen=destination;selectedTicket=null;draw() }
    private fun draw() {
        statusView=null;requestList=null
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;fitsSystemWindows=true;setBackgroundColor(Color.rgb(244,247,248)) }
        val header=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(px(20),px(12),px(20),px(10));setBackgroundColor(ink) }
        TextView(this).apply { text="LA MART";textSize=23f;setTypeface(null,Typeface.BOLD);setTextColor(Color.WHITE);header.addView(this) }
        TextView(this).apply { text="Receptionist • ${if(screen=="Choose") "Setup" else if(screen=="Employee setup" || relay.config.role=="EMPLOYEE") "Employee phone" else "Main phone"} • v0.2.2";textSize=14f;setTextColor(Color.WHITE);header.addView(this) }
        root.addView(header)
        page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(px(20),px(12),px(20),px(24)) }
        root.addView(ScrollView(this).apply { addView(page) },LinearLayout.LayoutParams(-1,0,1f))
        if(screen !in listOf("Choose","Main setup","Employee setup")) {
            val nav=LinearLayout(this)
            listOf("Messages","Offers","More").forEach { name -> Button(this).apply { text=name;isAllCaps=false;textSize=16f;nav.addView(this,LinearLayout.LayoutParams(0,px(56),1f));setOnClickListener { go(name) } } }
            root.addView(nav)
        }
        setContentView(root)
        when(screen) {
            "Choose" -> choose()
            "Main setup" -> mainSetup()
            "Employee setup" -> employeeSetup()
            "Messages" -> home()
            "Reply" -> selectedTicket?.let { replyScreen(it) }
            "Connect" -> connectScreen()
            "Check" -> checks()
            "Offers" -> offers()
            "Customers" -> customers()
            "Delivery" -> delivery()
            else -> more()
        }
    }
    private fun choose() {
        label("Which phone is this?",26f)
        label("Set up once. After that, just open the app and reply to customers.")
        button("This is the MAIN phone",true) { go("Main setup") }
        label("The store number customers text.",14f)
        button("This is the EMPLOYEE phone",true) { go("Employee setup") }
        label("The employee who answers customer questions.",14f)
        if(relay.config.configured()) button("Keep my current setup") { go("Messages") }
    }
    private fun mainSetup() {
        label("Set up the main phone",25f)
        val main=field("Store / main phone number",relay.config.main,20,true)
        val employee=field("Employee phone number",relay.config.employee,20,true)
        button("Start receptionist",true) {
            val m=Rules.phone(main.text.toString());val e=Rules.phone(employee.text.toString())
            require(m!=null && e!=null && m!=e) { "Enter two different US phone numbers." }
            val key=relay.config.key.takeIf { Protocol.validKey(it) } ?: Protocol.newKey()
            saveConnection("MAIN",ConnectionDetails(m!!,e!!,key)) { startPhone() }
        }
        button("Back") { go("Choose") }
    }
    private fun employeeSetup() {
        label("Connect the employee phone",25f)
        label("On the main phone, tap Connect employee phone → Copy connection code. Paste that code here.")
        val code=field("Connection code",limit=400).apply { inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        button("Paste connection code") {
            val clip=getSystemService(ClipboardManager::class.java).primaryClip
            code.setText(clip?.getItemAt(0)?.coerceToText(this) ?: "")
        }
        button("Connect and start",true) {
            val details=Pairing.decode(code.text.toString()) ?: error("Paste the full connection code from the main phone.")
            saveConnection("EMPLOYEE",details) { startPhone() }
        }
        if(relay.config.configured()) button("Use saved connection",true) { startPhone() }
        button("Back") { go("Choose") }
    }
    private fun saveConnection(role: String,details: ConnectionDetails,then: ()->Unit) {
        val changed=role!=relay.config.role || details.main!=relay.config.main || details.employee!=relay.config.employee || details.key!=relay.config.key
        fun save() {
            synchronized(IncomingSms.lock) {
                if(changed) {
                    relay.config.enabled=false;relay.config.available=false;relay.config.availableAt=0;relay.config.lastPeerAt=0;relay.config.checkAt=0
                    relay.db.writableDatabase.execSQL("UPDATE outbox SET state='CANCELLED' WHERE state='QUEUED'")
                }
                relay.config.role=role;relay.config.main=details.main;relay.config.employee=details.employee;relay.config.key=details.key
            }
            then()
        }
        if(changed && relay.config.configured()) AlertDialog.Builder(this).setTitle("Use this connection?").setMessage("Your saved messages stay on this phone. Texts still waiting to send will be cancelled.").setPositiveButton("Connect") { _,_->safe { save() } }.setNegativeButton("Cancel",null).show()
        else save()
    }
    private fun startPhone() {
        check(relay.config.configured()) { "Connect this phone first." }
        if(!PhoneChecks.smsAllowed(this)) {
            pendingStart=true
            val permissions=mutableListOf(Manifest.permission.RECEIVE_SMS,Manifest.permission.SEND_SMS)
            if(Build.VERSION.SDK_INT>=33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(permissions.toTypedArray(),10)
            return
        }
        pendingStart=false
        relay.config.enabled=true;relay.config.lastProblem=""
        if(relay.config.role=="EMPLOYEE") relay.availability(true)
        relay.checkConnection();SmsWork.kick(this);go("Messages")
    }
    override fun onRequestPermissionsResult(requestCode: Int,permissions: Array<out String>,results: IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,results)
        if(requestCode==10 && pendingStart) {
            if(PhoneChecks.smsAllowed(this)) safe { startPhone() }
            else { pendingStart=false;go("Check");alert("SMS access is needed","Open Android app settings → Permissions → SMS → Allow. Then return and tap Start.") }
        }
    }
    private fun home() {
        label("Messages",26f)
        statusView=label("",17f).apply { setTypeface(null,Typeface.BOLD) }
        refreshStatus()
        val working=relay.config.ready() && (relay.config.role=="MAIN" || relay.config.employeeReady())
        if(!working || !PhoneChecks.smsAllowed(this)) button(if(!PhoneChecks.smsAllowed(this)) "Allow SMS and start" else "Start",true) { startPhone() }
        else button(if(relay.config.role=="MAIN") "Receptionist ON • Stop" else "Working • Stop") {
            if(relay.config.role=="EMPLOYEE") {
                // Keep the SMS transport on so the not-working notice and connection checks can finish.
                relay.availability(false)
            } else relay.config.enabled=false
            go("Messages")
        }
        if(relay.config.role=="MAIN" && relay.config.lastPeerAt==0L) button("Connect employee phone",true) { go("Connect") }
        button("Check my phone") { go("Check") }
        requestList=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;page.addView(this) }
        refreshHome()
    }
    private fun refreshStatus() {
        val c=relay.config
        val status=when {
            !PhoneChecks.smsAllowed(this) -> "SMS access needed. Tap Allow SMS and start."
            !c.ready() -> "Stopped. Tap Start to answer new texts."
            c.role=="EMPLOYEE" && !c.employeeReady() -> "Not working. Tap Start to receive requests."
            c.lastProblem.isNotBlank() -> c.lastProblem
            c.checkAt>0 && System.currentTimeMillis()-c.checkAt<45_000 -> "Checking the other phone…"
            c.checkAt>0 -> "Other phone has not answered. Tap Check my phone."
            c.lastPeerAt==0L -> "On • Other phone has not connected yet."
            c.role=="MAIN" && !c.employeeReady() -> "On • Employee is not working. Requests are saved here."
            else -> "On • Phones connected"
        }
        statusView?.text=status
    }
    private fun refreshHome() {
        refreshStatus()
        val list=requestList ?: return
        if(screen!="Messages") return
        list.removeAllViews()
        val tickets=relay.db.tickets()
        if(tickets.isEmpty()) label(if(relay.config.role=="MAIN") "No customer SMS yet. Send a Text message / SMS to the store number to test." else "No requests yet. Keep this phone started; customer requests will appear here automatically.",16f,list)
        tickets.forEach { t ->
            val state=if(relay.config.role!="MAIN") "" else if(t.delivered) "Employee received" else if(t.routed) "Waiting for employee confirmation" else "Saved • waiting to forward"
            button("${t.phone}\n${t.body.take(100)}${if(state.isEmpty()) "" else "\n$state"}",parent=list) { selectedTicket=t;screen="Reply";draw() }
        }
    }
    private fun connectScreen() {
        label("Connect employee phone",25f)
        label("Copy this connection code. On the employee phone, choose Employee phone and paste it. It fills in both numbers and pairs the phones.")
        val code=Pairing.encode(relay.config.main,relay.config.employee,relay.config.key)
        button("Copy connection code",true) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LAM connection code",code))
            Toast.makeText(this,"Copied. Paste on the employee phone.",Toast.LENGTH_LONG).show()
        }
        button("Share code privately with employee") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,code),"Send to your employee only"))
        }
        label("Share only with the employee: this code lets that phone send replies through the store number.",14f)
        label("Main: ${relay.config.main}\nEmployee: ${relay.config.employee}")
        button("Test connection",true) { active();relay.checkConnection();go("Check") }
        button("Back to messages") { go("Messages") }
    }
    private fun checks() {
        label("Check my phone",25f)
        statusView=label("",18f).apply { setTypeface(null,Typeface.BOLD) };refreshStatus()
        label("1. SMS access: ${if(PhoneChecks.smsAllowed(this)) "Allowed" else "NEEDED"}")
        if(!PhoneChecks.smsAllowed(this)) button("Allow SMS access",true) { startPhone() }
        label("2. Receptionist: ${if(relay.config.ready()) "Started" else "Stopped"}")
        if(!relay.config.ready() && relay.config.configured()) button("Start",true) { startPhone() }
        label("3. SMS SIM: ${if(PhoneChecks.simChosen()) "Default SIM selected" else "Check your default text-message SIM"}")
        button("Open mobile / SIM settings") { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
        label("4. Incoming SMS: ${if(relay.config.lastIncomingAt==0L) "None detected by this app yet" else DateFormat.getDateTimeInstance().format(Date(relay.config.lastIncomingAt))}")
        label("For testing, send a Text message / SMS. RCS / chat messages do not reach this SMS app. If a text is only in regular Messages and this line never changes, check SMS access and send the test as SMS.",15f)
        label("5. Other phone: ${if(relay.config.lastPeerAt==0L) "Not confirmed" else "Confirmed " + DateFormat.getDateTimeInstance().format(Date(relay.config.lastPeerAt))}")
        button("Test connection to other phone",true) { active();relay.checkConnection();refreshStatus() }
        label("Keep both phones started. If there is no answer after 45 seconds, check SMS access on the other phone, update both apps, and reconnect with the same connection code.",15f)
        if(relay.config.role=="MAIN") button("Copy connection code") { go("Connect") }
        else button("Paste a new connection code") { go("Employee setup") }
        button("Copy status for help") {
            val c=relay.config
            val whenReceived=if(c.lastIncomingAt==0L) "None" else DateFormat.getDateTimeInstance().format(Date(c.lastIncomingAt))
            val report="LAM Receptionist 0.2.2\nPhone: ${if(c.role=="MAIN") "Main" else "Employee"}\nStarted: ${c.ready()}\nSMS access: ${PhoneChecks.smsAllowed(this)}\nDefault SMS SIM: ${PhoneChecks.simChosen()}\nLast incoming SMS: $whenReceived\nOther phone confirmed: ${c.lastPeerAt>0}\nWaiting texts: ${relay.db.outbox().count { it.state=="QUEUED" }}\nFailed texts: ${relay.db.outbox().count { it.state=="FAILED" }}\nProblem: ${c.lastProblem.ifBlank { "None recorded" }}"
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LAM status",report))
            Toast.makeText(this,"Status copied. Paste it when asking for help.",Toast.LENGTH_LONG).show()
        }
        button("See text delivery / errors") { go("Delivery") }
        button("Open Android app settings") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) }
        label("If Android delays reception, open Battery in app settings and allow background use. On both phones, use automatic date and time.",14f)
    }
    private fun active() {
        check(relay.config.ready()) { "Tap Start first." }
        check(PhoneChecks.smsAllowed(this)) { "Allow SMS access first." }
    }
    private fun replyScreen(t: Ticket) {
        label(t.phone,24f);label(t.body)
        relay.db.history(t.id).filter { !it.startsWith("Customer:") }.forEach { label(it,14f) }
        val reply=field("Your reply",limit=1000)
        button("Send reply",true) {
            active();require(reply.text.isNotBlank()) { "Type your reply." }
            relay.reply(t,reply.text.toString());Toast.makeText(this,"Reply queued through the store phone",Toast.LENGTH_LONG).show();go("Messages")
        }
        if(relay.config.role=="MAIN") button("Send this request to employee again") {
            active();AlertDialog.Builder(this).setTitle("Send request again?").setMessage("This notifies the employee again. It does not send another customer greeting.").setPositiveButton("Send request") { _,_->safe { relay.resendRequest(t);go("Messages") } }.setNegativeButton("Cancel",null).show()
        }
        button("Back") { go("Messages") }
    }
    private fun offers() {
        label("Offers",26f);label("Customers are added automatically. OUT or STOP turns off offers and keeps the customer record.",15f)
        val title=field("Offer message",limit=200)
        val link=field("Facebook, Instagram or TikTok link",limit=1000)
        button(if(relay.config.role=="MAIN") "Review offer" else "Send to main phone for review",true) {
            active();require(title.text.isNotBlank() && Rules.socialLink(link.text.toString())) { "Enter a message and an HTTPS Facebook, Instagram or TikTok link." }
            if(relay.config.role=="MAIN") relay.db.draft(title.text.toString(),link.text.toString().trim()) else relay.sendPacket("PROMO",title.text.toString(),link.text.toString().trim())
            go("Offers")
        }
        if(relay.config.role=="MAIN") relay.db.drafts().forEach { d ->
            label("${d.title}\n${d.link}")
            button("Send to subscribed customers") {
                active();val phones=relay.db.subscribers();check(phones.isNotEmpty()) { "There are no customers currently subscribed to offers." }
                val automatic=phones.count { !relay.db.optedIn(it) }
                val audienceNote=if(automatic>0) "$automatic added automatically (no recorded marketing consent). Send only where you have the required permission." else "All recipients subscribed by JOIN."
                AlertDialog.Builder(this).setTitle("Send to ${phones.size} customers?").setMessage("${d.title}\n${d.link}\n\n${phones.joinToString("\n")}\n\n$audienceNote\nUnsubscribe instructions are included.").setPositiveButton("Send") { _,_->safe { relay.db.approve(d);SmsWork.kick(this);go("Offers") } }.setNegativeButton("Cancel",null).show()
            }
        }
    }
    private fun more() {
        label("More",26f)
        button("Check my phone",true) { go("Check") }
        if(relay.config.role=="MAIN" && relay.config.configured()) button("Connect employee phone") { go("Connect") }
        button("Change phone setup") { go("Choose") }
        button("Text delivery / errors") { go("Delivery") }
        if(relay.config.role=="MAIN") button("Customers and export") { go("Customers") }
        label("SMS receptionist v0.2.2. Customer requests stay on these phones. Calls and RCS are handled by your normal phone apps.",14f)
    }
    private fun customers() {
        label("Customers",26f)
        label("${relay.db.subscribers().size} subscribed to offers")
        button("Export customer list") {
            pendingExport=relay.db.customerCsv()
            @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(Intent.EXTRA_TITLE,"LA_Mart_Customers.csv"),44)
        }
        relay.db.customers().forEach { label(it) }
    }
    private fun delivery() {
        label("Text delivery",26f)
        label("Sent means the carrier accepted the text, not that it was read. Failed multipart texts may have arrived partly. They are not automatically resent.",14f)
        button("Refresh") { SmsWork.kick(this);go("Delivery") }
        relay.db.outbox().forEach { row ->
            label("${row.state} • ${row.phone}\n${if(row.body.startsWith("LAM1|")) "Phone connection / relay" else row.body}${if(row.detail.isEmpty()) "" else "\n"+row.detail}",15f)
        }
    }
    @Deprecated("Legacy callback for Android 8+")
    override fun onActivityResult(requestCode: Int,resultCode: Int,data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==44 && resultCode==RESULT_OK) safe {
            val uri=data?.data ?: return@safe;val content=pendingExport ?: return@safe
            (contentResolver.openOutputStream(uri) ?: error("Cannot open export destination")).use { it.write(content.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this,"Customer list exported",Toast.LENGTH_LONG).show()
        }
        if(requestCode==44) pendingExport=null
    }
}
