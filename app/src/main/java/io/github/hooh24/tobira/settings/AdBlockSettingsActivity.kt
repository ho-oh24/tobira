package io.github.hooh24.tobira.settings

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.adblock.AdBlocker
import io.github.hooh24.tobira.adblock.FilterSubscription
import io.github.hooh24.tobira.adblock.UrlParts
import io.github.hooh24.tobira.databinding.ActivityAdBlockSettingsBinding
import io.github.hooh24.tobira.databinding.DialogFilterListAddBinding
import io.github.hooh24.tobira.databinding.ItemFilterListBinding
import io.github.hooh24.tobira.theme.themeColor
import io.github.hooh24.tobira.ui.ShortDateTime
import java.text.NumberFormat

/**
 * Ad blocking (#7): global switch, subscribed ABP filter lists, manual update, allowed sites.
 * Tracker blocking (#36): a switch for the built-in tracker lists.
 */
class AdBlockSettingsActivity : SettingsBaseActivity() {

    private lateinit var binding: ActivityAdBlockSettingsBinding
    private lateinit var adBlocker: AdBlocker
    private var lists: List<FilterSubscription> = emptyList()
    private val adapter = ListAdapter()
    private val dateFormat by lazy { ShortDateTime(this) }
    private val numberFormat = NumberFormat.getIntegerInstance()
    private val onChanged: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdBlockSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            root = binding.root,
            header = binding.header,
            title = R.string.settings_ad_block,
            actionIcon = R.drawable.ic_add,
            actionDescription = R.string.cd_add,
            onAction = { showAddDialog() },
        )

        adBlocker = AdBlocker.get(this)
        adBlocker.start()

        binding.rowAdBlockEnabled.setOnClickListener { adBlocker.setEnabled(!adBlocker.enabled) }
        binding.rowTrackerBlockEnabled.setOnClickListener {
            adBlocker.setTrackerBlockEnabled(!adBlocker.trackerBlockEnabled)
        }
        binding.rowAdBlockUpdate.setOnClickListener {
            if (!adBlocker.updating) adBlocker.updateNow()
        }
        binding.rowAdBlockAllowed.setOnClickListener { showAllowedSites() }
        binding.txtSettingsEmpty.setText(R.string.engines_empty)
        binding.settingsRecycler.layoutManager = LinearLayoutManager(this)
        binding.settingsRecycler.adapter = adapter
        adBlocker.addListener(onChanged)
        render()
    }

    override fun onDestroy() {
        adBlocker.removeListener(onChanged)
        super.onDestroy()
    }

    private fun render() {
        val adEnabled = adBlocker.enabled
        val trackerEnabled = adBlocker.trackerBlockEnabled
        val all = adBlocker.subscriptions
        binding.switchAdBlock.isChecked = adEnabled
        binding.switchTrackerBlock.isChecked = trackerEnabled
        binding.txtTrackerBlockStatus.text = all.filter { it.tracker }.joinToString(" / ") { list ->
            if (trackerEnabled) "${list.displayName} · ${statusText(list)}" else list.displayName
        }
        val anyActive = adEnabled || trackerEnabled
        binding.rowAdBlockUpdate.isEnabled = anyActive
        binding.rowAdBlockUpdate.alpha = if (anyActive) 1f else 0.4f
        binding.txtAdBlockUpdateStatus.text = if (adBlocker.updating) getString(R.string.ad_block_updating) else ""
        val allowedCount = adBlocker.allowedHostList.size
        binding.txtAdBlockAllowedCount.text = if (allowedCount > 0) allowedCount.toString() else ""
        lists = all.filterNot { it.tracker }
        adapter.notifyDataSetChanged()
        binding.txtSettingsEmpty.visibility = if (lists.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun statusText(list: FilterSubscription): String {
        if (list.lastUpdated == 0L) {
            return getString(if (list.failed) R.string.ad_block_list_failed else R.string.ad_block_list_never)
        }
        val text = resources.getQuantityString(
            R.plurals.ad_block_list_status,
            list.ruleCount,
            numberFormat.format(list.ruleCount),
            dateFormat.format(list.lastUpdated),
        )
        return if (list.failed) "$text · ${getString(R.string.ad_block_list_failed)}" else text
    }

    private fun confirmDelete(list: FilterSubscription) {
        MaterialAlertDialogBuilder(this)
            .setTitle(list.displayName)
            .setPositiveButton(R.string.action_delete) { _, _ -> adBlocker.removeSubscription(list.id) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showAddDialog() {
        val dialogBinding = DialogFilterListAddBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cd_add)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.cd_add, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        fun tryAdd(): Boolean {
            var url = dialogBinding.inputFilterListUrl.text?.toString().orEmpty().trim()
            if (url.isNotEmpty() && !url.contains("://")) url = "https://$url"
            val scheme = url.substringBefore("://").lowercase()
            if ((scheme != "https" && scheme != "http") || UrlParts.host(url) == null) {
                Toast.makeText(this, R.string.toast_ad_block_url_invalid, Toast.LENGTH_SHORT).show()
                return false
            }
            if (!adBlocker.addSubscription(url)) {
                Toast.makeText(this, R.string.toast_ad_block_duplicate, Toast.LENGTH_SHORT).show()
                return false
            }
            return true
        }

        dialogBinding.inputFilterListUrl.setOnEditorActionListener { _, _, _ ->
            if (tryAdd()) dialog.dismiss()
            true
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (tryAdd()) dialog.dismiss()
        }
        dialogBinding.inputFilterListUrl.requestFocus()
    }

    /** Allowed (ad-block off) sites; uncheck to remove. */
    private fun showAllowedSites() {
        val hosts = adBlocker.allowedHostList.sorted()
        if (hosts.isEmpty()) {
            Toast.makeText(this, R.string.engines_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val checked = BooleanArray(hosts.size) { true }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ad_block_allowed_sites)
            .setMultiChoiceItems(hosts.toTypedArray(), checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(R.string.action_save) { _, _ ->
                adBlocker.setAllowedHosts(hosts.filterIndexed { i, _ -> checked[i] }.toSet())
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private inner class ListAdapter : RecyclerView.Adapter<ListAdapter.Holder>() {

        inner class Holder(val binding: ItemFilterListBinding) : RecyclerView.ViewHolder(binding.root)

        override fun getItemCount(): Int = lists.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFilterListBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val list = lists[position]
            val b = holder.binding
            b.txtFilterListName.text = list.displayName
            b.txtFilterListStatus.text = statusText(list)
            b.btnFilterListToggle.imageTintList = ColorStateList.valueOf(
                if (list.enabled) themeColor(R.attr.themeAccent) else getColor(R.color.border_input),
            )
            b.btnFilterListToggle.setOnClickListener { adBlocker.setSubscriptionEnabled(list.id, !list.enabled) }
            b.btnFilterListDelete.setOnClickListener { confirmDelete(list) }
            b.root.setOnClickListener { adBlocker.setSubscriptionEnabled(list.id, !list.enabled) }
        }
    }
}
