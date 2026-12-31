package com.lamart.receptionist

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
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
    private var screen="Requests"
    private var pendingExport: String?=null
    private val ink=Color.rgb(18,60,67)
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pendingExport=state?.getString("pendingExport")
        relay=Relay(this)
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if(!relay.config.ready()) screen="Setup"
        SmsWork.watchdog(this)
        draw()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingExport?.let { outState.putString("pendingExport",it) }
    }
    override fun onResume() { super.onResume(); if(::relay.isInitialized) { SmsWork.kick(this); draw() } }
    private fun label(text: String, size: Float=16f, parent: LinearLayout=page): TextView = TextView(this).apply {
        this.text=text; textSize=size; setTextColor(ink); setPadding(4,10,4,10); setTextIsSelectable(true); parent.addView(this)
    }
    private fun button(text: String, parent: LinearLayout=page, action: ()->Unit): Button = Button(this).apply {
        this.text=text; isAllCaps=false; parent.addView(this); setOnClickListener { try { action() } catch(e: Exception) { alert("Please check",e.message ?: "Operation could not complete.") } }
    }
    private fun input(hint: String, value: String="", max: Int=1000, parent: LinearLayout=page): EditText = EditText(this).apply {
        this.hint=hint; setText(value); textSize=16f; filters=arrayOf(InputFilter.LengthFilter(max)); parent.addView(this)
    }
    private fun alert(title: String, text: String) { AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("OK",null).show() }
    private fun active() { check(relay.config.ready()) { "Save setup, grant SMS permissions and enable the receptionist first." }; check(checkSelfPermission(Manifest.permission.SEND_SMS)==PackageManager.PERMISSION_GRANTED) { "Grant SMS permission in Setup." } }
    private fun draw() {
        val root=LinearLayout(this).apply { fitsSystemWindows=true; orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(244,247,248)) }
        val header=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,20,20,12); setBackgroundColor(ink) }
        TextView(this).apply { text="LA MART\nCellphone Receptionist"; textSize=24f; setTextColor(Color.WHITE); header.addView(this) }
        TextView(this).apply { text="${if(relay.config.role=="MAIN") "Main Phone" else "Employee Phone"}  •  ${if(relay.config.ready()) "Enabled" else "Paused / setup required"}"; setTextColor(Color.WHITE); textSize=14f; header.addView(this) }
        root.addView(header)
        val tabs=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        val menu=listOf("Requests","Promotions") + (if(relay.config.role=="MAIN") listOf("Customers") else emptyList()) + listOf("Outbox","Setup")
        menu.forEach { name -> Button(this).apply { text=name; isAllCaps=false; textSize=12f; tabs.addView(this,LinearLayout.LayoutParams(0,-2,1f)); setOnClickListener { screen=name; draw() } } }
        root.addView(tabs)
        val scroll=ScrollView(this)
        page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,12,20,32) }
        scroll.addView(page); root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f)); setContentView(root)
        label(screen,23f)
        when(screen) { "Setup"->setup(); "Requests"->requests(); "Promotions"->promotions(); "Customers"->customers(); "Outbox"->outbox() }
    }
    private fun setup() {
        label("Install this same app on both phones. Enter the same main number, employee number and pairing code on both. Customer phones do not need the app.")
        val roles=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Main Phone","Employee Phone")); setSelection(if(relay.config.role=="MAIN") 0 else 1); page.addView(this) }
        val main=input("Main phone number",relay.config.main,20).apply { inputType=InputType.TYPE_CLASS_PHONE }
        val employee=input("Employee phone number",relay.config.employee,20).apply { inputType=InputType.TYPE_CLASS_PHONE }
        val key=input("32-character pairing code",relay.config.key,32).apply { inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        button("Generate new pairing code") { key.setText(Protocol.newKey()); alert("Copy to the other phone","Save this code on BOTH phones. Old paired commands stop working after the code changes.") }
        button("Copy pairing code") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LAM pairing code",key.text.toString())); Toast.makeText(this,"Pairing code copied. Share privately.",Toast.LENGTH_LONG).show() }
        button("Save setup") {
            val m=Rules.phone(main.text.toString()); val e=Rules.phone(employee.text.toString()); val k=key.text.toString().trim().lowercase()
            require(m!=null && e!=null && m!=e) { "Enter two different US phone numbers." }
            require(Protocol.validKey(k)) { "Generate or enter a 32-character hexadecimal pairing code." }
            val role=if(roles.selectedItemPosition==0) "MAIN" else "EMPLOYEE"
            val changed=m!=relay.config.main || e!=relay.config.employee || k!=relay.config.key || role!=relay.config.role
            fun save() {
                synchronized(IncomingSms.lock) {
                    if(changed) {
                        relay.config.enabled=false; relay.config.available=false; relay.config.availableAt=0
                        relay.db.writableDatabase.execSQL("UPDATE outbox SET state='CANCELLED' WHERE state='QUEUED'")
                    }
                    relay.config.main=m!!; relay.config.employee=e!!; relay.config.key=k; relay.config.role=role
                }
                draw(); alert("Setup saved","Grant SMS permissions, then enable the receptionist. On the employee phone, tap Available to start receiving requests.")
            }
            if(changed && relay.config.key.isNotEmpty()) AlertDialog.Builder(this).setTitle("Change phone pairing?").setMessage("This pauses reception, cancels queued outgoing texts, and clears employee availability. Already submitted SMS cannot be recalled. Historical requests stay on this phone; check them before enabling a different role.").setPositiveButton("Save changes") { _,_->save() }.setNegativeButton("Cancel",null).show() else save()
        }
        button("Grant SMS and notification permissions") {
            val permissions=mutableListOf(Manifest.permission.RECEIVE_SMS,Manifest.permission.SEND_SMS)
            if(Build.VERSION.SDK_INT>=33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(permissions.toTypedArray(),10)
        }
        button(if(relay.config.enabled) "Pause receptionist" else "Enable receptionist") {
            check(Protocol.validKey(relay.config.key) && Rules.phone(relay.config.main)!=null && Rules.phone(relay.config.employee)!=null) { "Save setup first." }
            check(checkSelfPermission(Manifest.permission.RECEIVE_SMS)==PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.SEND_SMS)==PackageManager.PERMISSION_GRANTED) { "Grant SMS permissions first." }
            relay.config.enabled=!relay.config.enabled
            if(relay.config.enabled) SmsWork.kick(this)
            draw()
        }
        label("SMS permission: ${if(checkSelfPermission(Manifest.permission.RECEIVE_SMS)==PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.SEND_SMS)==PackageManager.PERMISSION_GRANTED) "Granted" else "Needed"}")
        button("Open Android app settings") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) }
        label("Use an active SMS SIM on each phone. On dual-SIM phones, choose the correct default SMS SIM in Android settings. Keep both phones powered on and allow background use. This version handles SMS only; calls and MMS are handled by your existing phone apps.",14f)
    }
    private fun requests() {
        if(relay.config.role=="EMPLOYEE") {
            label(if(relay.config.employeeReady()) "You are available. Renew at the start of each shift (12-hour expiry)." else "You are unavailable. Tap Available to receive new requests.")
            button("Available / renew shift") { active(); relay.availability(true); draw() }
            button("Unavailable") { active(); relay.availability(false); draw() }
        } else {
            label("Employee: ${if(relay.config.employeeReady()) "Available" else "Unavailable / shift expired"}. Requests are saved while no employee is available.")
            button("Forward waiting requests") { active(); relay.routeWaiting(); draw() }
        }
        button("Refresh requests") { draw() }
        val tickets=relay.db.tickets()
        if(tickets.isEmpty()) label("No customer requests yet. Text the main phone from a separate customer phone after setup.")
        tickets.forEach { t ->
            button("#${t.id}  ${t.phone}\n${DateFormat.getDateTimeInstance().format(Date(t.at))}\n${t.body.take(120)}") { detail(t) }
        }
    }
    private fun detail(t: Ticket) {
        page.removeAllViews(); label("Request #${t.id}",22f); label(t.phone); label(t.body)
        relay.db.history(t.id).filter { !it.startsWith("Customer:") }.forEach { label(it,14f) }
        val text=input("Type reply (up to 1,000 characters)")
        button(if(relay.config.role=="MAIN") "Send reply to customer" else "Send reply through main phone") {
            active(); require(text.text.isNotBlank()) { "Enter a reply." }
            AlertDialog.Builder(this).setTitle("Send this reply?").setMessage("To ${t.phone} through the main phone:\n\n${text.text}").setPositiveButton("Send") { _,_->
                relay.reply(t,text.text.toString()); Toast.makeText(this,"Reply queued. Check Outbox for carrier status.",Toast.LENGTH_LONG).show(); draw()
            }.setNegativeButton("Cancel",null).show()
        }
        button("Back to requests") { draw() }
    }
    private fun promotions() {
        label("Customers opt in by texting JOIN to the main phone. STOP removes them from promotional sends immediately. Service messages do not grant promotional permission.")
        val title=input("Promotion message",max=200)
        val link=input("https:// Facebook, Instagram or TikTok link",max=1000)
        button(if(relay.config.role=="MAIN") "Save promotion for review" else "Send promotion to main phone for review") {
            active(); require(title.text.isNotBlank() && Rules.socialLink(link.text.toString())) { "Enter a message and a valid HTTPS Facebook, Instagram or TikTok link." }
            if(relay.config.role=="MAIN") relay.db.draft(title.text.toString(),link.text.toString().trim()) else relay.sendPacket("PROMO",title.text.toString(),link.text.toString().trim())
            draw(); Toast.makeText(this,"Promotion saved / queued for review.",Toast.LENGTH_LONG).show()
        }
        if(relay.config.role=="MAIN") {
            label("Pending review",20f)
            relay.db.drafts().forEach { d ->
                label("${d.title}\n${d.link}")
                button("Review recipients and send") {
                    active(); val recipients=relay.db.subscribers()
                    check(recipients.isNotEmpty()) { "No customers have opted in. Customers must text JOIN first." }
                    AlertDialog.Builder(this).setTitle("Send to ${recipients.size} opted-in customers?").setMessage("${d.title}\n${d.link}\n\n${recipients.joinToString("\n")}\n\nSTOP unsubscribe text is added automatically.").setPositiveButton("Queue promotion") { _,_->
                        val count=relay.db.approve(d); SmsWork.kick(this); draw(); alert("Promotion queued","$count customers queued. Check Outbox. Unsubscribes are checked again before SMS submission.")
                    }.setNegativeButton("Cancel",null).show()
                }
            }
        }
    }
    private fun customers() {
        label("Customer records are created only when someone texts your main phone. No sample phone numbers are added. Each record has an E.164 phone number, promotional preference, consent timestamp and original consent text.")
        button("Export customer records (.csv)") {
            pendingExport=relay.db.customerCsv()
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(Intent.EXTRA_TITLE,"LA_Mart_Customers.csv"),44)
        }
        relay.db.customers().forEach { label(it) }
        label("Opted in: ${relay.db.subscribers().size}",18f)
    }
    @Deprecated("Legacy result callback supported on Android 8+")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==44 && resultCode==RESULT_OK) {
            val uri=data?.data ?: return
            val content=pendingExport ?: return
            try {
                val output=contentResolver.openOutputStream(uri) ?: error("Cannot open export destination")
                output.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this,"Customer records exported",Toast.LENGTH_LONG).show()
            } catch(e: Exception) { alert("Export failed",e.message ?: "Choose another location.") }
        }
        if(requestCode==44) pendingExport=null
    }
    private fun outbox() {
        label("SENT means the phone/carrier accepted every SMS part; it does not confirm delivery or reading. FAILED can mean partial delivery. SUBMITTING means the result is pending or unknown. Failed/unknown texts are never automatically resent.",14f)
        button("Refresh / process queued texts") { active(); SmsWork.kick(this); draw() }
        button("Cancel all queued texts") {
            AlertDialog.Builder(this).setTitle("Cancel waiting texts?").setMessage("Already submitted texts cannot be recalled.").setPositiveButton("Cancel queued") { _,_->
                synchronized(IncomingSms.lock) { relay.db.writableDatabase.execSQL("UPDATE outbox SET state='CANCELLED' WHERE state='QUEUED'") }; draw()
            }.setNegativeButton("Keep",null).show()
        }
        relay.db.outbox().forEach { row -> label("${row.state} • ${row.phone} • ${row.kind}\n${if(row.body.startsWith("LAM1|")) "Paired-phone relay message" else row.body}",14f) }
    }
}
