package com.antigravity.jarvis

import android.app.Application
import com.antigravity.jarvis.data.AppPreferences

class JarvisApp : Application() {

    lateinit var preferences: AppPreferences
        private set

    companion object {
        lateinit var instance: JarvisApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        preferences = AppPreferences(this)

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            android.util.Log.e("JarvisApp", "Uncaught exception on thread ${thread.name}", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}
