package io.github.hooh24.tobira.settings

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivitySettingsListBinding
import io.github.hooh24.tobira.databinding.DialogSearchEngineEditBinding
import io.github.hooh24.tobira.databinding.ItemSearchEngineBinding
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines
import io.github.hooh24.tobira.storage.BookmarkStore
import io.github.hooh24.tobira.storage.HomeImages
import io.github.hooh24.tobira.storage.SearchEngineStore
import io.github.hooh24.tobira.theme.themeColor
import java.util.UUID

/** Search engines for `<keyword> <query>` (#5): add / edit / delete and pick the default. */
class SearchEngineSettingsActivity : SettingsBaseActivity() {

    private lateinit var binding: ActivitySettingsListBinding
    private lateinit var store: SearchEngineStore
    private lateinit var config: SearchConfig
    private lateinit var images: HomeImages
    private val adapter = EngineAdapter()

    /** Takes the logo chosen while the edit dialog is open (#152). */
    private var onLogoPicked: ((Uri) -> Unit)? = null
    private val logoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onLogoPicked?.invoke(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            root = binding.root,
            header = binding.header,
            title = R.string.settings_search_engines,
            actionIcon = R.drawable.ic_add,
            actionDescription = R.string.cd_add,
            onAction = { showEditDialog(null) },
        )

        store = SearchEngineStore.forContext(this)
        config = store.load()
        images = HomeImages.get(this)
        // Loads them, should the browser itself not be running.
        images.keepIconsOf(BookmarkStore.forContext(this).getAll(), config)

        binding.txtSettingsEmpty.setText(R.string.engines_empty)
        binding.settingsRecycler.layoutManager = LinearLayoutManager(this)
        binding.settingsRecycler.adapter = adapter
        render()
    }

    private fun update(newConfig: SearchConfig) {
        config = newConfig
        store.save(newConfig)
        render()
    }

    private fun render() {
        adapter.notifyDataSetChanged()
        binding.txtSettingsEmpty.visibility = if (config.engines.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun setDefault(engine: SearchEngine) {
        update(config.copy(defaultId = engine.id))
    }

    private fun confirmDelete(engine: SearchEngine) {
        MaterialAlertDialogBuilder(this)
            .setTitle(engine.displayName)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                val remaining = config.engines.filterNot { it.id == engine.id }
                val defaultId = config.defaultId.takeIf { id -> remaining.any { it.id == id } }
                    ?: remaining.firstOrNull()?.id
                update(SearchConfig(remaining, defaultId))
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /** [original] null = add. */
    private fun showEditDialog(original: SearchEngine?) {
        val dialogBinding = DialogSearchEngineEditBinding.inflate(layoutInflater)
        if (original != null) {
            dialogBinding.inputEngineKeyword.setText(original.keyword)
            dialogBinding.inputEngineName.setText(original.name)
            dialogBinding.inputEngineUrl.setText(original.urlTemplate)
        }

        var logo: Bitmap? = null
        var logoChanged = false
        var dialogDismissed = false
        fun showLogo() {
            // One that is still loading, or lost, can be removed as well.
            val chosen = if (logoChanged) logo != null else original?.icon != null
            dialogBinding.imgEngineLogo.setImageBitmap(if (logoChanged) logo else images.icon(original?.icon))
            dialogBinding.imgEngineLogo.isVisible = chosen
            dialogBinding.btnEngineLogoReset.isVisible = chosen
        }
        showLogo()
        val onImagesChanged = { showLogo() }
        images.addListener(onImagesChanged)
        dialogBinding.btnEngineLogoPick.setOnClickListener {
            logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        dialogBinding.btnEngineLogoReset.setOnClickListener {
            logo = null
            logoChanged = true
            showLogo()
        }
        onLogoPicked = { uri ->
            images.readLogo(uri) { picked ->
                if (dialogDismissed || isDestroyed) return@readLogo
                if (picked == null) {
                    Toast.makeText(this, R.string.toast_picture_failed, Toast.LENGTH_SHORT).show()
                } else {
                    logo = picked
                    logoChanged = true
                    showLogo()
                }
            }
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (original == null) R.string.cd_add else R.string.action_edit)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        fun trySave(): Boolean {
            val keyword = dialogBinding.inputEngineKeyword.text?.toString().orEmpty().trim()
            val name = dialogBinding.inputEngineName.text?.toString().orEmpty().trim()
            var url = dialogBinding.inputEngineUrl.text?.toString().orEmpty().trim()
            if (url.isNotEmpty() && !url.contains("://")) url = "https://$url"

            val error = when {
                !SearchEngines.isValidKeyword(keyword) -> R.string.toast_engine_keyword_invalid
                config.engines.any { it.id != original?.id && it.keyword.equals(keyword, ignoreCase = true) } ->
                    R.string.toast_engine_keyword_duplicate
                !SearchEngines.isValidTemplate(url) -> R.string.toast_engine_url_invalid
                else -> null
            }
            if (error != null) {
                Toast.makeText(this, error, Toast.LENGTH_SHORT).show()
                return false
            }

            val icon = if (logoChanged) logo?.let { images.addIcon(it) } else original?.icon
            val engines = if (original == null) {
                config.engines + SearchEngine(UUID.randomUUID().toString(), keyword, name, url, icon)
            } else {
                config.engines.map {
                    if (it.id == original.id) it.copy(keyword = keyword, name = name, urlTemplate = url, icon = icon) else it
                }
            }
            update(config.copy(engines = engines, defaultId = config.defaultId ?: engines.firstOrNull()?.id))
            return true
        }

        dialogBinding.inputEngineUrl.setOnEditorActionListener { _, _, _ ->
            if (trySave()) dialog.dismiss()
            true
        }
        dialog.setOnDismissListener {
            dialogDismissed = true
            onLogoPicked = null
            images.removeListener(onImagesChanged)
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        // Validate before closing so a typo doesn't throw away the input.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (trySave()) dialog.dismiss()
        }
        dialogBinding.inputEngineKeyword.requestFocus()
    }

    private inner class EngineAdapter : RecyclerView.Adapter<EngineAdapter.Holder>() {

        inner class Holder(val binding: ItemSearchEngineBinding) : RecyclerView.ViewHolder(binding.root)

        override fun getItemCount(): Int = config.engines.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemSearchEngineBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val engine = config.engines[position]
            val isDefault = engine.id == config.defaultEngine?.id
            val b = holder.binding
            b.txtEngineKeyword.text = engine.keyword
            b.txtEngineName.text = engine.displayName
            b.txtEngineUrl.text = engine.urlTemplate
            b.btnEngineDefault.imageTintList = ColorStateList.valueOf(
                if (isDefault) themeColor(R.attr.themeAccent) else getColor(R.color.border_input),
            )
            b.btnEngineDefault.setOnClickListener { setDefault(engine) }
            b.btnEngineDelete.setOnClickListener { confirmDelete(engine) }
            b.root.setOnClickListener { showEditDialog(engine) }
        }
    }
}
