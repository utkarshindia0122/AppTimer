package com.example.apptimer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ResetReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val serviceIntent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_RESET
        }
        context.startService(serviceIntent)
    }
}
