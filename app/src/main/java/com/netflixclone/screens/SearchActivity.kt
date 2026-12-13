package com.netflixclone.screens

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.netflixclone.R
import com.netflixclone.adapters.MediaItemsAdapter
import com.netflixclone.adapters.TopMoviesController
import com.netflixclone.data.SearchResultsViewModel
import com.netflixclone.data_models.Media
import com.netflixclone.data_models.Movie
import com.netflixclone.databinding.ActivitySearchBinding
import com.netflixclone.extensions.hide
import com.netflixclone.extensions.hideKeyboard
import com.netflixclone.extensions.show
import com.netflixclone.extensions.toMediaBsData
import com.netflixclone.plugins.PluginManager
import com.netflixclone.plugins.PluginRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@AndroidEntryPoint
class SearchActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySearchBinding
    private val searchResultsViewModel: SearchResultsViewModel by viewModels()
    private lateinit var topSearchesController: TopMoviesController
    private lateinit var searchResultsAdapter: MediaItemsAdapter
    private lateinit var pluginSearchAdapter: PluginSearchAdapter
    private var pluginSearchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        PluginRepository.init(this)
        setupUI()
        setupViewModel()
        fetchData()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.clearSearchIcon.setOnClickListener {
            binding.searchTextInput.setText("")
        }

        pluginSearchAdapter = PluginSearchAdapter(this::handleMediaClick)
        searchResultsAdapter = MediaItemsAdapter(this::handleMediaClick)
        binding.resultsList.adapter = searchResultsAdapter

        binding.searchTextInput.addTextChangedListener {
            val query = it.toString().trim()
            handleSearchQueryChanged(query)
        }

        topSearchesController = TopMoviesController(this::handleMovieClick)
        binding.topSearchesList.adapter = topSearchesController.adapter
        binding.topSearchesList.setOnTouchListener { _, _ ->
            hideKeyboard()
            binding.searchTextInput.clearFocus()
            false
        }

        binding.resultsList.setOnTouchListener { _, _ ->
            hideKeyboard()
            binding.searchTextInput.clearFocus()
            false
        }
    }

    private fun handleSearchQueryChanged(query: String) {
        pluginSearchJob?.cancel()

        if (query.isEmpty()) {
            binding.emptySearchContent.show()
            binding.searchResultsContent.hide()
            binding.searchResultsLoader.hide()
            return
        }

        val hasActivePlugins = PluginManager.getInstance(this).getActiveApis().isNotEmpty()
        if (hasActivePlugins) {
            if (binding.resultsList.adapter !== pluginSearchAdapter) {
                binding.resultsList.adapter = pluginSearchAdapter
            }
            binding.emptySearchContent.hide()
            binding.searchResultsContent.show()
            binding.searchResultsLoader.show()

            pluginSearchJob = lifecycleScope.launch {
                delay(450L)
                val results = PluginRepository.searchAllPlugins(this@SearchActivity, query)
                binding.searchResultsLoader.hide()
                pluginSearchAdapter.submitList(results)
            }
        } else {
            if (binding.resultsList.adapter !== searchResultsAdapter) {
                binding.resultsList.adapter = searchResultsAdapter
            }
            searchResultsViewModel.fetchSearchResults(query)
            updateUI()
        }
    }

    private fun handleMovieClick(movie: Movie) {
        hideKeyboard()
        binding.searchTextInput.clearFocus()
        MediaDetailsBottomSheet.newInstance(movie.toMediaBsData())
            .show(supportFragmentManager, movie.id.toString())
    }

    private fun handleMediaClick(media: Media) {
        hideKeyboard()
        binding.searchTextInput.clearFocus()
        if (media is Media.Movie) {
            MediaDetailsBottomSheet.newInstance(media.toMediaBsData())
                .show(supportFragmentManager, media.id.toString())
        } else if (media is Media.Tv) {
            MediaDetailsBottomSheet.newInstance(media.toMediaBsData())
                .show(supportFragmentManager, media.id.toString())
        }
    }

    private fun setupViewModel() {
        searchResultsViewModel.popularMoviesLoading.observe(this) { }
        searchResultsViewModel.popularMovies.observe(this) {
            if (it != null) {
                topSearchesController.setData(it)
            }
        }
        searchResultsViewModel.searchResultsLoading.observe(this) { loading ->
            if (binding.resultsList.adapter === searchResultsAdapter) {
                val searchResults = searchResultsViewModel.searchResults.value
                if (loading && searchResults == null) {
                    binding.searchResultsLoader.show()
                } else {
                    binding.searchResultsLoader.hide()
                }
            }
        }
        searchResultsViewModel.searchResults.observe(this) {
            if (binding.resultsList.adapter === searchResultsAdapter) {
                searchResultsAdapter.submitList(it)
            }
        }
    }

    private fun updateUI() {
        val query = binding.searchTextInput.text.trim().toString()
        if (query.isEmpty()) {
            binding.emptySearchContent.show()
            binding.searchResultsContent.hide()
        } else {
            val searchResultsLoading = searchResultsViewModel.searchResultsLoading.value ?: false
            val searchResults = searchResultsViewModel.searchResults.value
            binding.emptySearchContent.hide()
            binding.searchResultsContent.show()

            if (searchResultsLoading && searchResults == null) {
                binding.searchResultsLoader.show()
            } else {
                binding.searchResultsLoader.hide()
            }
        }
    }

    private fun fetchData() {
        searchResultsViewModel.fetchPopularMovies()
    }

    private class PluginSearchAdapter(
        private val onItemClick: (Media) -> Unit
    ) : RecyclerView.Adapter<PluginSearchAdapter.SearchViewHolder>() {

        private var items: List<Media> = emptyList()

        fun submitList(newItems: List<Media>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SearchViewHolder {
            val ctx = parent.context
            val density = ctx.resources.displayMetrics.density
            fun dp(v: Int): Int = (v * density).toInt()

            val card = FrameLayout(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(170)
                ).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
                setBackgroundColor(Color.parseColor("#181820"))
                isFocusable = true
                isFocusableInTouchMode = false
                foreground = ctx.getDrawable(R.drawable.tv_focus_selector)
            }

            val poster = ImageView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
            }

            val titleTv = TextView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
                setBackgroundColor(Color.parseColor("#CC0B0B0F"))
                setTextColor(Color.WHITE)
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(6), dp(5), dp(6), dp(5))
            }

            card.addView(poster)
            card.addView(titleTv)
            return SearchViewHolder(card, poster, titleTv)
        }

        override fun onBindViewHolder(holder: SearchViewHolder, position: Int) {
            val media = items[position]
            val (title, posterUrl) = when (media) {
                is Media.Movie -> media.title to media.posterPath
                is Media.Tv -> media.name to media.posterPath
                else -> "" to null
            }
            holder.titleTv.text = title
            Glide.with(holder.posterView)
                .load(posterUrl)
                .centerCrop()
                .into(holder.posterView)

            holder.itemView.setOnClickListener {
                onItemClick(media)
            }
        }

        override fun getItemCount(): Int = items.size

        class SearchViewHolder(
            view: View,
            val posterView: ImageView,
            val titleTv: TextView
        ) : RecyclerView.ViewHolder(view)
    }
}
