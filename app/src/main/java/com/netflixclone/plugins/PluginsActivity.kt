package com.netflixclone.plugins

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.netflixclone.R
import com.netflixclone.databinding.ActivityPluginsBinding
import com.netflixclone.databinding.ItemPluginBinding
import kotlinx.coroutines.launch

class PluginsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPluginsBinding
    private lateinit var pluginManager: PluginManager
    private lateinit var installedAdapter: PluginsAdapter
    private lateinit var repoAdapter: RepoPluginsAdapter

    private val pickCs3Launcher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            installFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPluginsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        pluginManager = PluginManager.getInstance(this)
        setupRecyclerViews()
        setupListeners()
        refreshList()
    }

    private fun setupRecyclerViews() {
        installedAdapter = PluginsAdapter(
            onToggle = { plugin, enabled ->
                pluginManager.setPluginEnabled(plugin.id, enabled)
                refreshList()
            },
            onDelete = { plugin ->
                pluginManager.removePlugin(plugin.id)
                Toast.makeText(this, "Removed ${plugin.name}", Toast.LENGTH_SHORT).show()
                refreshList()
            }
        )
        binding.rvPlugins.layoutManager = LinearLayoutManager(this)
        binding.rvPlugins.adapter = installedAdapter

        repoAdapter = RepoPluginsAdapter { item ->
            installRepoItem(item)
        }
        binding.rvRepoPlugins.layoutManager = LinearLayoutManager(this)
        binding.rvRepoPlugins.adapter = repoAdapter
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnCloseRepo.setOnClickListener {
            binding.repoSection.visibility = View.GONE
        }

        binding.btnInstallFile.setOnClickListener {
            pickCs3Launcher.launch(arrayOf("*/*"))
        }

        binding.btnInstallUrl.setOnClickListener {
            val url = binding.etPluginUrl.text?.toString()?.trim().orEmpty()
            if (url.isBlank()) {
                Toast.makeText(this, "Please enter a Repo JSON or .cs3 URL", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            loadRepoFromUrl(url)
        }
    }

    private fun installFromUri(uri: android.net.Uri) {
        setLoading(true, "Installing .cs3 plugin...")
        lifecycleScope.launch {
            val result = pluginManager.installFromUri(uri)
            setLoading(false)
            result.onSuccess { list ->
                val names = list.joinToString { it.name }
                Toast.makeText(this@PluginsActivity, "Installed: $names", Toast.LENGTH_SHORT).show()
                refreshList()
            }.onFailure { err ->
                Toast.makeText(
                    this@PluginsActivity,
                    "Install failed: ${err.javaClass.simpleName}: ${err.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun loadRepoFromUrl(url: String) {
        setLoading(true, "Fetching repository plugins...")
        lifecycleScope.launch {
            val result = pluginManager.fetchRepoPlugins(url)
            setLoading(false)
            result.onSuccess { items ->
                if (items.size == 1 && url.endsWith(".cs3", ignoreCase = true)) {
                    installRepoItem(items.first())
                } else {
                    binding.repoSection.visibility = View.VISIBLE
                    binding.tvRepoHeader.text = "Repository (${items.size} plugins)"
                    repoAdapter.submitList(items, pluginManager.getInstalledPlugins())
                }
            }.onFailure { err ->
                Toast.makeText(
                    this@PluginsActivity,
                    "Repo error: ${err.message ?: "Failed to load URL"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun installRepoItem(item: RepoPluginItem) {
        setLoading(true, "Installing ${item.name}...")
        lifecycleScope.launch {
            val result = pluginManager.installSinglePluginFromUrl(item.url)
            setLoading(false)
            result.onSuccess { list ->
                val names = list.joinToString { it.name }
                Toast.makeText(this@PluginsActivity, "Installed: $names", Toast.LENGTH_SHORT).show()
                refreshList()
            }.onFailure { err ->
                Toast.makeText(
                    this@PluginsActivity,
                    "${item.name} error: ${err.javaClass.simpleName}: ${err.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setLoading(loading: Boolean, message: String = "") {
        binding.loadingLayout.visibility = if (loading) View.VISIBLE else View.GONE
        binding.tvStatus.text = message
        binding.btnInstallFile.isEnabled = !loading
        binding.btnInstallUrl.isEnabled = !loading
    }

    private fun refreshList() {
        val plugins = pluginManager.getInstalledPlugins()
        binding.tvInstalledHeader.text = "Installed Plugins (${plugins.size})"
        installedAdapter.submitList(plugins)
        repoAdapter.updateInstalled(plugins)
        binding.tvEmptyPlugins.visibility = if (plugins.isEmpty()) View.VISIBLE else View.GONE
    }

    private class RepoPluginsAdapter(
        private val onInstallClick: (RepoPluginItem) -> Unit
    ) : RecyclerView.Adapter<RepoPluginsAdapter.RepoViewHolder>() {

        private var items: List<RepoPluginItem> = emptyList()
        private var installedNames: Set<String> = emptySet()

        fun submitList(newItems: List<RepoPluginItem>, installed: List<InstalledPlugin>) {
            items = newItems
            installedNames = installed.map { it.name.lowercase() }.toSet()
            notifyDataSetChanged()
        }

        fun updateInstalled(installed: List<InstalledPlugin>) {
            installedNames = installed.map { it.name.lowercase() }.toSet()
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RepoViewHolder {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#1B1B26"))
                setPadding(24, 20, 24, 20)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 14
                }
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 16
                }
            }

            val tvName = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val tvDesc = TextView(ctx).apply {
                setTextColor(Color.parseColor("#9A9AAA"))
                textSize = 12f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }

            textCol.addView(tvName)
            textCol.addView(tvDesc)

            val btnInstall = Button(ctx).apply {
                text = "Install"
                isAllCaps = false
                setTextColor(Color.WHITE)
                textSize = 13f
                isFocusable = true
                isFocusableInTouchMode = false
                setBackgroundColor(Color.parseColor("#E50914"))
                foreground = ctx.getDrawable(R.drawable.tv_focus_selector)
                setPadding(28, 8, 28, 8)
            }

            row.addView(textCol)
            row.addView(btnInstall)

            return RepoViewHolder(row, tvName, tvDesc, btnInstall)
        }

        override fun onBindViewHolder(holder: RepoViewHolder, position: Int) {
            val item = items[position]
            holder.tvName.text = "${item.name} (v${item.version})"
            holder.tvDesc.text = item.description.ifBlank { item.url }

            val isInstalled = installedNames.contains(item.name.lowercase())
            holder.btnInstall.text = if (isInstalled) "Installed ✓" else "Install"
            holder.btnInstall.setBackgroundColor(
                if (isInstalled) Color.parseColor("#263A29") else Color.parseColor("#E50914")
            )
            holder.btnInstall.setOnClickListener {
                onInstallClick(item)
            }
        }

        override fun getItemCount(): Int = items.size

        class RepoViewHolder(
            view: View,
            val tvName: TextView,
            val tvDesc: TextView,
            val btnInstall: Button
        ) : RecyclerView.ViewHolder(view)
    }

    private class PluginsAdapter(
        private val onToggle: (InstalledPlugin, Boolean) -> Unit,
        private val onDelete: (InstalledPlugin) -> Unit
    ) : RecyclerView.Adapter<PluginsAdapter.PluginViewHolder>() {

        private var items: List<InstalledPlugin> = emptyList()

        fun submitList(newItems: List<InstalledPlugin>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PluginViewHolder {
            val binding = ItemPluginBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return PluginViewHolder(binding)
        }

        override fun onBindViewHolder(holder: PluginViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class PluginViewHolder(
            private val binding: ItemPluginBinding
        ) : RecyclerView.ViewHolder(binding.root) {

            fun bind(plugin: InstalledPlugin) {
                binding.tvPluginName.text = plugin.name
                binding.tvPluginUrl.text = plugin.mainUrl.ifBlank { plugin.className }

                binding.switchEnabled.setOnCheckedChangeListener(null)
                binding.switchEnabled.isChecked = plugin.enabled
                binding.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
                    onToggle(plugin, isChecked)
                }

                binding.btnDelete.setOnClickListener {
                    onDelete(plugin)
                }
            }
        }
    }
}
