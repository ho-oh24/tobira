package io.github.hooh24.tobira.settings

import android.os.Bundle
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivityBarSettingsBinding

/** Where the tab bar and the address bar are and what is in them (#131). */
class BarSettingsActivity : SettingsBaseActivity() {
    private lateinit var rows: SettingRows

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityBarSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(binding.root, binding.header, R.string.settings_bars)
        rows = SettingRows(binding.settingsEntries)
        rows.show(SettingsCatalog(this) { rows.refresh() }.bars())
    }
}
