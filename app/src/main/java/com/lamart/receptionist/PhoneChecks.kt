package com.lamart.receptionist

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager

object UiEvents {
    const val CHANGED="com.lamart.receptionist.CHANGED"
    fun changed(context: Context) { context.sendBroadcast(Intent(CHANGED).setPackage(context.packageName)) }
}
object PhoneChecks {
    fun smsAllowed(context: Context) = context.checkSelfPermission(Manifest.permission.RECEIVE_SMS)==PackageManager.PERMISSION_GRANTED && context.checkSelfPermission(Manifest.permission.SEND_SMS)==PackageManager.PERMISSION_GRANTED
    fun manager(context: Context): SmsManager {
        val id=SubscriptionManager.getDefaultSmsSubscriptionId()
        val base=if(Build.VERSION.SDK_INT>=31) context.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
        return if(id>=0) {
            if(Build.VERSION.SDK_INT>=31) base.createForSubscriptionId(id) else @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(id)
        } else base
    }
    fun simChosen() = SubscriptionManager.getDefaultSmsSubscriptionId()>=0
}
object SmsFailures {
    fun describe(code: Int, noDefault: Boolean=false): String = when {
        noDefault -> "Choose a default SIM for text messages in Android settings."
        code==Activity.RESULT_OK -> ""
        code==SmsManager.RESULT_ERROR_RADIO_OFF -> "Mobile radio is off. Turn off airplane mode."
        code==SmsManager.RESULT_ERROR_NO_SERVICE -> "No mobile service. Check signal and the SMS plan."
        code==SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "Android has limited SMS sending. Check the phone for an Allow prompt."
        code==SmsManager.RESULT_ERROR_FDN_CHECK_FAILURE -> "The SIM's fixed dialing restriction blocked this text."
        else -> "Carrier could not send this text (code $code). Check mobile service and the default SMS SIM."
    }
    fun exception(error: Exception): String = when(error) {
        is SecurityException -> "SMS permission is missing. Tap Allow SMS access."
        is IllegalArgumentException -> "Check the destination phone number and SMS SIM."
        is UnsupportedOperationException -> "This device or SIM does not support sending SMS."
        else -> "SMS sending failed. Check mobile service and the default SMS SIM."
    }
}
