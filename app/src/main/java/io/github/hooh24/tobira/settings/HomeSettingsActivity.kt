package io.github.hooh24.tobira.settings

import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivityHomeSettingsBinding
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.storage.HomeImages
import io.github.hooh24.tobira.ui.HomeBackgroundDrawable

/** Look of the new tab page (#98): background picture and which parts it shows. */
class HomeSettingsActivity : SettingsBaseActivity() {
    private lateinit var binding: ActivityHomeSettingsBinding
    private lateinit var prefs: BrowserPrefs
    private lateinit var images: HomeImages
    private val onImagesChanged = { renderBackground() }

    private val pickBackground = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@registerForActivityResult
        // It may finish after this screen is closed.
        val appContext = applicationContext
        images.setBackground(uri) { saved ->
            if (!saved) Toast.makeText(appContext, R.string.toast_picture_failed, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(binding.root, binding.header, R.string.settings_home)
        prefs = BrowserPrefs(this)
        images = HomeImages.get(this)

        binding.rowBackground.icSettingsEntry.setImageResource(R.drawable.ic_image)
        binding.rowBackground.txtSettingsEntry.setText(R.string.home_background)
        binding.rowBackground.root.setOnClickListener {
            pickBackground.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.rowBackgroundRemove.icSettingsEntry.setImageResource(R.drawable.ic_delete)
        binding.rowBackgroundRemove.txtSettingsEntry.setText(R.string.home_background_remove)
        binding.rowBackgroundRemove.root.setOnClickListener { images.removeBackground() }

        binding.sliderDim.valueTo = BrowserPrefs.MAX_HOME_DIM.toFloat()
        binding.sliderDim.value = prefs.homeBackgroundDim.toFloat()
        binding.sliderDim.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            prefs.homeBackgroundDim = value.toInt()
            renderBackground()
        }

        SettingRows(binding.homeToggles).showItems(SettingsCatalog(this) {}.homeToggles())

        images.addListener(onImagesChanged)
        renderBackground()
    }

    override fun onDestroy() {
        images.removeListener(onImagesChanged)
        super.onDestroy()
    }

    private fun renderBackground() {
        val picture = images.background
        binding.backgroundPreview.background = picture?.let { HomeBackgroundDrawable(it, prefs.homeBackgroundDim) }
        for (view in listOf(binding.backgroundPreview, binding.dimRow, binding.rowBackgroundRemove.root)) {
            view.isVisible = picture != null
        }
    }
}
