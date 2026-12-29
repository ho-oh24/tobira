package io.github.hooh24.tobira

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.os.Process
import android.util.Log
import io.github.hooh24.tobira.backup.SettingsRestorer
import io.github.hooh24.tobira.i18n.AppLanguages
import io.github.hooh24.tobira.pdf.PdfShare
import io.github.hooh24.tobira.theme.ColorThemes
import io.github.hooh24.tobira.theme.DisplayModes
import kotlin.concurrent.thread

class TobiraApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (!Process.isIsolated()) AppLanguages.load(this)
    }

    override fun getResources(): Resources = AppLanguages.localized(super.getResources())

    override fun onCreate() {
        super.onCreate()
        // The PDF render process (#116) can reach no files.
        if (Process.isIsolated()) return
        registerActivityLifecycleCallbacks(ColorThemes)
        AppLanguages.migrate(this)
        // Before any screen reads its settings.
        runCatching { SettingsRestorer.forContext(this).finishInterrupted() }
            .onFailure { Log.w("TobiraApp", "settings restore not finished", it) }
        DisplayModes.apply(this)
        thread(name = "pdf-share-cleanup", isDaemon = true) { PdfShare.deleteOld(this) }
    }
}
