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
import io.github.hooh24.tobira.adblock.UrlParts
import io.github.hooh24.tobira.databinding.ActivitySearchFilterSettingsBinding
import io.github.hooh24.tobira.databinding.DialogFilterListAddBinding
import io.github.hooh24.tobira.databinding.ItemFilterListBinding
import io.github.hooh24.tobira.searchfilter.SearchResultFilter
import io.github.hooh24.tobira.theme.themeColor
import io.github.hooh24.tobira.ui.ShortDateTime
import java.text.NumberFormat

/**
 * Search result site exclusion (#70): global switch, subscribed uBlacklist lists, manual update.
 */
class SearchFilterSettingsActivity : SettingsBaseActivity() {

    private lateinit var binding: ActivitySearchFilterSettingsBinding
    private lateinit var filter: SearchResultFilter
    private var lists: List<SearchResultFilter.Subscription> = emptyList()
    private val adapter = ListAdapter()
    private val dateFormat by lazy { ShortDateTime(this) }
    private val numberFormat = NumberFormat.getIntegerInstance()
    private val onChanged: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchFilterSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            root = binding.root,
            header = binding.header,
            title = R.string.settings_search_filter,
            actionIcon = R.drawable.ic_add,
            actionDescription = R.string.cd_add,
            onAction = { showAddDialog() },
        )

        filter = SearchResultFilter.get(this)
        filter.start()

        binding.rowSearchFilterEnabled.setOnClickListener { filter.setEnabled(!filter.enabled) }
        binding.rowSearchFilterUpdate.setOnClickListener {
            if (!filter.updating) filter.updateNow()
        }
        binding.txtSettingsEmpty.setText(R.string.engines_empty)
        binding.settingsRecycler.layoutManager = LinearLayoutManager(this)
        binding.settingsRecycler.adapter = adapter
        filter.addListener(onChanged)
        render()
    }

    override fun onDestroy() {
        filter.removeListener(onChanged)
        super.onDestroy()
    }

    private fun render() {
        binding.switchSearchFilter.isChecked = filter.enabled
        binding.rowSearchFilterUpdate.isEnabled = filter.enabled
        binding.rowSearchFilterUpdate.alpha = if (filter.enabled) 1f else 0.4f
        binding.txtSearchFilterUpdateStatus.text = if (filter.updating) getString(R.string.ad_block_updating) else ""
        lists = filter.subscriptions
        adapter.notifyDataSetChanged()
        binding.txtSettingsEmpty.visibility = if (lists.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun statusText(list: SearchResultFilter.Subscription): String {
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

    private fun confirmDelete(list: SearchResultFilter.Subscription) {
        MaterialAlertDialogBuilder(this)
            .setTitle(list.displayName(this))
            .setPositiveButton(R.string.action_delete) { _, _ -> filter.removeSubscription(list.id) }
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
            if (!filter.addSubscription(url)) {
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

    private inner class ListAdapter : RecyclerView.Adapter<ListAdapter.Holder>() {

        inner class Holder(val binding: ItemFilterListBinding) : RecyclerView.ViewHolder(binding.root)

        override fun getItemCount(): Int = lists.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFilterListBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val list = lists[position]
            val b = holder.binding
            b.txtFilterListName.text = list.displayName(this@SearchFilterSettingsActivity)
            b.txtFilterListStatus.text = statusText(list)
            b.btnFilterListToggle.imageTintList = ColorStateList.valueOf(
                if (list.enabled) themeColor(R.attr.themeAccent) else getColor(R.color.border_input),
            )
            b.btnFilterListToggle.setOnClickListener { filter.setSubscriptionEnabled(list.id, !list.enabled) }
            b.btnFilterListDelete.setOnClickListener { confirmDelete(list) }
            b.root.setOnClickListener { filter.setSubscriptionEnabled(list.id, !list.enabled) }
        }
    }
}
