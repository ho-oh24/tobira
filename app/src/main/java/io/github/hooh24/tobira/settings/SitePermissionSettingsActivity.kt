package io.github.hooh24.tobira.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivitySettingsListBinding
import io.github.hooh24.tobira.databinding.ItemSitePermissionBinding
import io.github.hooh24.tobira.storage.SitePermissionStore

/** Remembered answers to sites' permission requests (#86); a deleted one is asked again. */
class SitePermissionSettingsActivity : SettingsBaseActivity() {

    private lateinit var binding: ActivitySettingsListBinding
    private lateinit var store: SitePermissionStore
    private var entries: List<SitePermissionStore.Entry> = emptyList()
    private val adapter = EntryAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            root = binding.root,
            header = binding.header,
            title = R.string.settings_site_permissions,
            actionIcon = R.drawable.ic_delete,
            actionDescription = R.string.action_clear_all,
            onAction = { confirmClear() },
        )
        store = SitePermissionStore.forContext(this)
        binding.txtSettingsEmpty.setText(R.string.engines_empty)
        binding.settingsRecycler.layoutManager = LinearLayoutManager(this)
        binding.settingsRecycler.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        entries = store.getAll()
        adapter.notifyDataSetChanged()
        binding.txtSettingsEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.header.btnSettingsAction.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.site_permission_clear_title)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                store.clear()
                render()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryAdapter.Holder>() {

        inner class Holder(val binding: ItemSitePermissionBinding) : RecyclerView.ViewHolder(binding.root)

        override fun getItemCount(): Int = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemSitePermissionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = entries[position]
            holder.binding.txtSitePermissionOrigin.text = entry.origin
            holder.binding.txtSitePermissionStatus.text = getString(
                R.string.site_permission_status,
                getString(entry.permission.label),
                getString(
                    if (entry.allowed) R.string.site_permission_status_allowed else R.string.site_permission_status_blocked,
                ),
            )
            holder.binding.btnSitePermissionDelete.setOnClickListener {
                store.remove(entry.origin, entry.permission)
                render()
            }
        }
    }
}
