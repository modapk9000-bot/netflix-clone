package com.lagradost.cloudstream3.plugins

import android.content.Context
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import com.netflixclone.plugins.CloudStreamNetwork
import com.netflixclone.plugins.PluginManager
import com.netflixclone.plugins.SavedRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Repository(
    val iconUrl: String? = null,
    val name: String = "",
    val description: String? = null,
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList()
)

object RepositoryManager {
    const val ONLINE_PLUGINS_FOLDER = "Extensions"

    val PREBUILT_REPOSITORIES: Array<RepositoryData>
        get() = getRepositories()

    private fun pm(): PluginManager? =
        CloudStreamApp.context?.let { PluginManager.getInstance(it) }

    fun getRepositories(): Array<RepositoryData> =
        pm()?.getSavedRepos()?.map {
            RepositoryData(it.iconUrl, it.name, it.url, it.description)
        }?.toTypedArray() ?: emptyArray()

    suspend fun parseRepoUrl(url: String): String? = withContext(Dispatchers.IO) {
        val ctx = CloudStreamApp.context ?: return@withContext url.trim().ifBlank { null }
        CloudStreamNetwork.resolveRepoInput(ctx, url)
    }

    suspend fun parseRepository(url: String): Repository? = withContext(Dispatchers.IO) {
        val ctx = CloudStreamApp.context ?: return@withContext null
        runCatching {
            val resolved = CloudStreamNetwork.resolveRepoInput(ctx, url) ?: url
            val text = CloudStreamNetwork.fetchTextWithFallback(ctx, resolved)
            val o = JSONObject(text.trim())
            val lists = o.optJSONArray("pluginLists")?.let { arr ->
                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            }.orEmpty()
            Repository(
                iconUrl = o.optString("iconUrl").ifBlank { null },
                name = o.optString("name", ""),
                description = o.optString("description").ifBlank { null },
                manifestVersion = o.optInt("manifestVersion", 1),
                pluginLists = lists
            )
        }.getOrNull()
    }

    suspend fun addRepository(repository: RepositoryData) {
        pm()?.saveRepo(
            SavedRepo(
                name = repository.name.ifBlank { repository.url.substringAfterLast('/') },
                url = repository.url,
                description = repository.description.orEmpty(),
                iconUrl = repository.iconUrl
            )
        )
    }

    suspend fun removeRepository(context: Context, repository: RepositoryData) {
        PluginManager.getInstance(context).removeRepo(repository.url)
    }
}

