package com.netflixclone.screens

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import com.netflixclone.R
import com.netflixclone.databinding.ActivityBottomNavBinding

object TabSignals {
    var newHotTick by mutableStateOf(0)
    var myNetflixTick by mutableStateOf(0)
    var activeTab by mutableStateOf(0)
    internal var switcher: ((Int) -> Unit)? = null

    fun openTab(index: Int) {
        switcher?.invoke(index)
    }
}

class BottomNavActivity : BaseActivity() {
    private lateinit var binding: ActivityBottomNavBinding
    private val fragmentFirstDisplay = mutableListOf(false, false, false)

    private val feedFragment = FeedFragment()
    private val comingSoonFragment = ComingSoonFragment()
    private val downloadsFragment = DownloadsFragment()
    private val fm = supportFragmentManager
    private var activeFragment: Fragment = feedFragment

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        binding = ActivityBottomNavBinding.inflate(layoutInflater)
        setContentView(binding.root)

        TabSignals.activeTab = 0
        TabSignals.switcher = { selectTab(it) }
        setupUI()
    }

    override fun onDestroy() {
        TabSignals.switcher = null
        super.onDestroy()
    }

    private fun setupUI() {
        fm.beginTransaction().apply {
            add(R.id.container, downloadsFragment, "downloads").hide(downloadsFragment)
            add(R.id.container, comingSoonFragment, "coming_soon").hide(comingSoonFragment)
            add(R.id.container, feedFragment, "home")
        }.commit()

        binding.floatingNavBar.setContent {
            FloatingNetflixNavBar(
                selected = TabSignals.activeTab,
                onSelect = { idx ->
                    if (idx == 2) startActivity(Intent(this, SearchActivity::class.java))
                    else selectTab(idx)
                }
            )
        }
    }

    private fun selectTab(idx: Int) {
        val target = when (idx) {
            0 -> feedFragment
            1 -> {
                if (!fragmentFirstDisplay[1]) { fragmentFirstDisplay[1] = true; comingSoonFragment.onFirstDisplay() }
                TabSignals.newHotTick++
                comingSoonFragment
            }
            3 -> {
                if (!fragmentFirstDisplay[2]) { fragmentFirstDisplay[2] = true; downloadsFragment.onFirstDisplay() }
                TabSignals.myNetflixTick++
                downloadsFragment
            }
            else -> return
        }
        if (activeFragment !== target) {
            fm.beginTransaction().hide(activeFragment).show(target).commitAllowingStateLoss()
            activeFragment = target
        }
        TabSignals.activeTab = idx
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val focused = currentFocus
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                focused != null &&
                isDescendantOf(focused, binding.floatingNavBar)
            ) {
                if (binding.container.requestFocus(View.FOCUS_UP)) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isDescendantOf(view: View, parent: ViewGroup): Boolean {
        var cur: View? = view
        while (cur != null) {
            if (cur === parent) return true
            cur = cur.parent as? View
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

@Composable
private fun FloatingNetflixNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) {
        (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            cfg.screenWidthDp > cfg.screenHeightDp
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (isTv) 120.dp else 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .then(if (isTv) Modifier.widthIn(max = 440.dp) else Modifier.fillMaxWidth())
                .height(62.dp)
                .shadow(16.dp, RoundedCornerShape(32.dp))
                .clip(RoundedCornerShape(32.dp))
                .background(Brush.verticalGradient(listOf(Color(0xEB22222B), Color(0xF2121218))))
                .border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))),
                    RoundedCornerShape(32.dp)
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            NavPillItem("Home", selected == 0, { onSelect(0) }) { active ->
                Icon(
                    imageVector = if (active) Icons.Filled.Home else Icons.Outlined.Home,
                    contentDescription = "Home",
                    tint = if (active) Color.White else Color(0xFF9C9CA8),
                    modifier = Modifier.size(23.dp)
                )
            }
            NavPillItem("New & Hot", selected == 1, { onSelect(1) }) { active ->
                val tint = if (active) Color.White else Color(0xFF9C9CA8)
                Box(
                    Modifier.size(21.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (active) Color.White else Color.Transparent)
                        .border(1.6.dp, tint, RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, "New & Hot", tint = if (active) Color.Black else tint, modifier = Modifier.size(14.dp))
                }
            }
            NavPillItem("Search", selected == 2, { onSelect(2) }) { active ->
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search",
                    tint = if (active) Color.White else Color(0xFF9C9CA8),
                    modifier = Modifier.size(23.dp)
                )
            }
            NavPillItem("My Netflix", selected == 3, { onSelect(3) }) { active ->
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(5.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFE50914), Color(0xFF8B0000))))
                        .border(if (active) 1.6.dp else 0.dp, if (active) Color.White else Color.Transparent, RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("N", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun RowScope.NavPillItem(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .weight(1f)
            .height(50.dp)
            .graphicsLayer { val s = if (focused) 1.07f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(24.dp))
            .background(if (active) Color(0x1EFFFFFF) else Color.Transparent)
            .border(if (focused) 1.8.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(24.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon(active)
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFF9C9CA8),
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
