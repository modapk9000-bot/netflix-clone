package com.netflixclone.plugins

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.netflixclone.databinding.ActivityPluginsBinding
import com.netflixclone.databinding.ItemPluginBinding
import kotlinx.coroutines.launch

class PluginsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPluginsBinding
    private lateinit var pluginManager: PluginManager
    private lateinit var adapter: PluginsAdapter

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
        setupRecyclerView()
        setupListeners()
        refreshList()
    }

    private fun setupRecyclerView() {
        adapter = PluginsAdapter(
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
        binding.rvPlugins.adapter = adapter
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnInstallFile.setOnClickListener {
            pickCs3Launcher.launch(arrayOf("*/*"))
        }

        binding.btnInstallUrl.setOnClickListener {
            val url = binding.etPluginUrl.text?.toString()?.trim().orEmpty()
            if (url.isBlank()) {
                Toast.makeText(this, "Please enter a .cs3 or repo URL", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            installFromUrl(url)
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
                    "Install failed: ${err.message ?: "Invalid .cs3"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun installFromUrl(url: String) {
        setLoading(true, "Downloading plugin(s)...")
        lifecycleScope.launch {
            val result = pluginManager.installFromUrl(url)
            setLoading(false)
            result.onSuccess { list ->
                binding.etPluginUrl.setText("")
                Toast.makeText(
                    this@PluginsActivity,
                    "Installed ${list.size} plugin(s)",
                    Toast.LENGTH_SHORT
                ).show()
                refreshList()
            }.onFailure { err ->
                Toast.makeText(
                    this@PluginsActivity,
                    "Error: ${err.message ?: "Failed to load URL"}",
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
        adapter.submitList(plugins)
        binding.tvEmptyPlugins.visibility = if (plugins.isEmpty()) View.VISIBLE else View.GONE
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
