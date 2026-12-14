package com.netflixclone.screens

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.lagradost.cloudstream3.Episode
import com.netflixclone.data.DemoData
import com.netflixclone.data_models.MediaBsData
import com.netflixclone.databinding.BottomSheetMediaDetailsBinding
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.ResolvedPluginContent
import kotlinx.coroutines.launch

class MediaDetailsBottomSheet(
    private val data: MediaBsData,
    private val autoPlay: Boolean = false
) : BottomSheetDialogFragment() {

    lateinit var binding: BottomSheetMediaDetailsBinding
    private var resolvedPluginContent: ResolvedPluginContent? = null
    private var isResolvingStream = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = BottomSheetMediaDetailsBinding.inflate(layoutInflater)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupUI()
        updateUI()
        if (PluginRepository.isPluginMedia(data.mediaId)) {
            loadPluginMetadata()
        }
    }

    private fun setupUI() {
        binding.closeIcon.setOnClickListener { dismiss() }

        binding.playLl.setOnClickListener {
            if (PluginRepository.isPluginMedia(data.mediaId)) {
                playPluginMedia(episodeIndex = 0, showServerPicker = false)
            } else {
                val title = data.title?.takeIf { it.isNotBlank() } ?: "Nightflix"
                val streamUrl = DemoData.getStreamUrlForMedia(data.mediaId, title)
                PlayerActivity.start(requireContext(), title = title, streamUrl = streamUrl)
                dismiss()
            }
        }

        binding.detailsButton.setOnClickListener {
            if (PluginRepository.isPluginMedia(data.mediaId)) {
                openPluginEpisodesOrServers()
            } else if (data.mediaType == "movie") {
                val intent = Intent(activity, MovieDetailsActivity::class.java)
                intent.putExtra("id", data.mediaId)
                startActivity(intent)
                dismiss()
            } else if (data.mediaType == "tv") {
                val intent = Intent(activity, TvDetailsActivity::class.java)
                intent.putExtra("id", data.mediaId)
                startActivity(intent)
                dismiss()
            }
        }
    }

    private fun updateUI() {
        if (data.mediaType == "movie" || data.mediaType == "tv") {
            Glide.with(this)
                .load(data.posterUrl)
                .transform(CenterCrop(), RoundedCorners(8))
                .into(binding.posterImage)
            binding.titleText.text = data.title
            binding.yearText.text = data.releaseYear
            binding.runtimeText.visibility = View.GONE
            binding.overviewText.text = data.overview
        }
    }

    private fun loadPluginMetadata() {
        val pluginItem = PluginRepository.getCachedItem(data.mediaId) ?: return
        binding.overviewText.text = "Loading details from ${pluginItem.apiName}..."

        viewLifecycleOwner.lifecycleScope.launch {
            val result = PluginRepository.loadMediaDetails(requireContext(), data.mediaId)
            result.onSuccess { content ->
                resolvedPluginContent = content
                binding.titleText.text = content.title
                if (content.year != null) binding.yearText.text = content.year.toString()

                if (!content.posterUrl.isNullOrBlank()) {
                    Glide.with(this@MediaDetailsBottomSheet)
                        .load(content.posterUrl)
                        .transform(CenterCrop(), RoundedCorners(8))
                        .into(binding.posterImage)
                }

                val metaParts = buildList {
                    content.ratingText?.let { add("★ $it") }
                    content.durationMins?.takeIf { it > 0 }?.let { add("${it}m") }
                    if (content.isSeries && content.episodes.isNotEmpty()) add("${content.episodes.size} Ep")
                }
                if (metaParts.isNotEmpty()) {
                    binding.runtimeText.text = metaParts.joinToString(" • ")
                    binding.runtimeText.visibility = View.VISIBLE
                }

                val tagLine = content.tags.take(3).takeIf { it.isNotEmpty() }?.joinToString(" • ")
                val plotText = content.plot?.takeIf { it.isNotBlank() } ?: "Source: ${pluginItem.apiName}"
                binding.overviewText.text = if (tagLine != null) "$tagLine\n$plotText" else plotText

                if (autoPlay) playPluginMedia(episodeIndex = 0, showServerPicker = false)
            }.onFailure { err ->
                val msg = err.message ?: "Unknown error"
                binding.overviewText.text = "Details error: $msg"
                if (autoPlay) {
                    showErrorDialog("Media Load Error", msg)
                }
            }
        }
    }

    private fun openPluginEpisodesOrServers() {
        if (isResolvingStream) return
        viewLifecycleOwner.lifecycleScope.launch {
            val content = resolvedPluginContent ?: run {
                binding.overviewText.text = "Fetching episodes & servers..."
                val res = PluginRepository.loadMediaDetails(requireContext(), data.mediaId)
                res.onFailure { err ->
                    val msg = err.message ?: "Unknown error"
                    binding.overviewText.text = "Details error: $msg"
                    showErrorDialog("Details Error", msg)
                    return@launch
                }
                res.getOrNull()?.also { resolvedPluginContent = it }
            } ?: return@launch

            if (content.isSeries && content.episodes.isNotEmpty()) {
                val labels = content.episodes.mapIndexed { idx, ep -> buildEpisodeLabel(idx, ep) }.toTypedArray()
                AlertDialog.Builder(requireContext(), android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("${content.title} - Select Episode")
                    .setItems(labels) { _, which -> playPluginMedia(episodeIndex = which, showServerPicker = true) }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                playPluginMedia(episodeIndex = 0, showServerPicker = true)
            }
        }
    }

    private fun playPluginMedia(episodeIndex: Int, showServerPicker: Boolean) {
        if (isResolvingStream) return
        isResolvingStream = true
        binding.overviewText.text = "Extracting stream link..."

        viewLifecycleOwner.lifecycleScope.launch {
            val content = resolvedPluginContent ?: run {
                val res = PluginRepository.loadMediaDetails(requireContext(), data.mediaId)
                res.onFailure { err ->
                    isResolvingStream = false
                    val msg = err.message ?: "Unknown error"
                    binding.overviewText.text = "Load error: $msg"
                    showErrorDialog("Media Load Error", msg)
                    return@launch
                }
                res.getOrNull()?.also { resolvedPluginContent = it }
            }

            if (content == null) {
                isResolvingStream = false
                return@launch
            }

            val selectedEpisode = content.episodes.getOrNull(episodeIndex)
            val targetDataUrl = if (content.isSeries) selectedEpisode?.data else content.movieDataUrl
            if (targetDataUrl.isNullOrBlank()) {
                isResolvingStream = false
                Toast.makeText(requireContext(), "No stream data available", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val playTitle = if (selectedEpisode != null) {
                "${content.title} - ${buildEpisodeLabel(episodeIndex, selectedEpisode)}"
            } else content.title

            val linksResult = PluginRepository.extractPlayableLinks(requireContext(), data.mediaId, targetDataUrl)
            isResolvingStream = false

            linksResult.onSuccess { links ->
                if (showServerPicker && links.size > 1) {
                    val serverLabels = links.map { link ->
                        val q = if (link.quality > 0) " (${link.quality}p)" else ""
                        "${link.name}$q"
                    }.toTypedArray()
                    AlertDialog.Builder(requireContext(), android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Select Server / Quality")
                        .setItems(serverLabels) { _, which ->
                            val chosen = links[which]
                            PluginRepository.lastStreamHeaders = buildMap {
                                putAll(chosen.headers)
                                if (chosen.referer.isNotBlank() && !containsKey("Referer")) put("Referer", chosen.referer)
                            }
                            PlayerActivity.start(requireContext(), title = playTitle, streamUrl = chosen.url)
                            dismiss()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    val best = links.first()
                    PlayerActivity.start(requireContext(), title = playTitle, streamUrl = best.url)
                    dismiss()
                }
            }.onFailure { err ->
                val msg = err.message ?: "No link found"
                binding.overviewText.text = "Stream error: $msg"
                showErrorDialog("Stream Extraction Error", msg)
            }
        }
    }

    private fun showErrorDialog(title: String, message: String) {
        if (!isAdded) return
        AlertDialog.Builder(requireContext(), android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun buildEpisodeLabel(index: Int, ep: Episode): String {
        val seasonPart = ep.season?.let { "S$it " } ?: ""
        val epNum = ep.episode ?: (index + 1)
        val titlePart = ep.name?.takeIf { it.isNotBlank() }?.let { " - $it" } ?: ""
        return "${seasonPart}E$epNum$titlePart"
    }

    companion object {
        fun newInstance(data: MediaBsData, autoPlay: Boolean = false): MediaDetailsBottomSheet =
            MediaDetailsBottomSheet(data, autoPlay)
    }
}
