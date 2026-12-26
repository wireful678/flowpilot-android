package com.example.automation

import android.app.Application
import com.example.automation.data.AutomationDatabase

class AutomationApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AutomationDatabase.get(this)
    }
}
