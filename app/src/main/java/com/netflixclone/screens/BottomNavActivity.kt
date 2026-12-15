package com.netflixclone.screens

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import com.netflixclone.R
import com.netflixclone.databinding.ActivityBottomNavBinding

object TabSignals {
    var newHotTick by mutableStateOf(0)
    var myNetflixTick by mutableStateOf(0)
}

class BottomNavActivity : BaseActivity() {
    private lateinit var binding: ActivityBottomNavBinding
    private val fragmentFirstDisplay = mutableListOf(false, false, false)

    private val feedFragment = FeedFragment()
    private val comingSoonFragment = ComingSoonFragment()
    private val downloadsFragment = DownloadsFragment()
    private val fragmentManager = supportFragmentManager
    private var activeFragment: Fragment = feedFragment

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        binding = ActivityBottomNavBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupUI()
        setupTvRemoteNavigation()
    }

    private fun setupUI() {
        binding.bottomNavView.menu.findItem(R.id.home)?.title = "Home"
        binding.bottomNavView.menu.findItem(R.id.coming_soon)?.title = "New & Hot"
        binding.bottomNavView.menu.findItem(R.id.downloads)?.title = "My Netflix"

        fragmentManager.beginTransaction().apply {
            add(R.id.container, downloadsFragment, "downloads").hide(downloadsFragment)
            add(R.id.container, comingSoonFragment, "coming_soon").hide(comingSoonFragment)
            add(R.id.container, feedFragment, "home")
        }.commit()

        binding.bottomNavView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.home -> {
                    fragmentManager.beginTransaction().hide(activeFragment).show(feedFragment).commit()
                    activeFragment = feedFragment
                    true
                }
                R.id.coming_soon -> {
                    if (!fragmentFirstDisplay[1]) {
                        fragmentFirstDisplay[1] = true
                        comingSoonFragment.onFirstDisplay()
                    }
                    TabSignals.newHotTick++
                    fragmentManager.beginTransaction().hide(activeFragment).show(comingSoonFragment).commit()
                    activeFragment = comingSoonFragment
                    true
                }
                R.id.downloads -> {
                    if (!fragmentFirstDisplay[2]) {
                        fragmentFirstDisplay[2] = true
                        downloadsFragment.onFirstDisplay()
                    }
                    TabSignals.myNetflixTick++
                    fragmentManager.beginTransaction().hide(activeFragment).show(downloadsFragment).commit()
                    activeFragment = downloadsFragment
                    true
                }
                else -> false
            }
        }
    }

    private fun setupTvRemoteNavigation() {
        binding.bottomNavView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        binding.bottomNavView.post {
            val menuView = binding.bottomNavView.getChildAt(0) as? ViewGroup ?: return@post
            for (i in 0 until menuView.childCount) {
                val tabView = menuView.getChildAt(i)
                tabView.isFocusable = true
                tabView.isFocusableInTouchMode = false
                tabView.foreground = ContextCompat.getDrawable(this, R.drawable.tv_focus_selector)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val focused = currentFocus
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                focused != null &&
                isDescendantOf(focused, binding.bottomNavView)
            ) {
                if (binding.container.requestFocus(View.FOCUS_UP)) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isDescendantOf(view: View, parent: ViewGroup): Boolean {
        var currentView: View? = view
        while (currentView != null) {
            if (currentView === parent) return true
            currentView = currentView.parent as? View
        }
        return false
    }

    override fun onAttachFragment(fragment: Fragment) {}

    fun onFeedFragmentViewCreated() {
        if (!fragmentFirstDisplay[0]) {
            fragmentFirstDisplay[0] = true
            feedFragment.onFirstDisplay()
        }
    }
}
