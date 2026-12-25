package com.mazokazorb.ikarifiles

import android.app.Application
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

class IkariFilesApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            log("CRASH", "${thread.name}: ${throwable.stackTraceToString().take(1200)}")
            defaultHandler?.uncaughtException(thread, throwable)
        }
        log("APP", "IkariFiles ${BuildConfig.VERSION_NAME} initialized")
    }

    companion object {
        @Volatile
        lateinit var instance: IkariFilesApp
            private set

        private const val MAX_LOGS = 200
        private val logs = CopyOnWriteArrayList<String>()
        private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

        fun log(tag: String, message: String) {
            val line = "${timeFmt.format(Date())} [$tag] $message"
            logs.add(line)
            while (logs.size > MAX_LOGS) {
                logs.removeAt(0)
            }
        }

        fun getLogsText(): String = logs.joinToString("\n")
    }
}
