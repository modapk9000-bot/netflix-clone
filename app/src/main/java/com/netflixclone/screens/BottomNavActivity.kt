package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import com.netflixclone.R
import com.netflixclone.databinding.ActivityBottomNavBinding
import com.netflixclone.plugins.ManageProfilesOverlay
import com.netflixclone.plugins.NotificationReadStore
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.ProfileAvatarBox
import com.netflixclone.plugins.ProfileStore
import com.netflixclone.plugins.WhoIsWatchingOverlay
import kotlinx.coroutines.delay

object TabSignals {
    var newHotTick by mutableStateOf(0)
    var myNetflixTick by mutableStateOf(0)
    var focusHomeTick by mutableStateOf(0)
    var focusNavTick by mutableStateOf(0)
    var activeTab by mutableStateOf(0)
    var activeOverlay by mutableStateOf<String?>(null)
    var myNetflixTargetCenter by mutableStateOf<Offset?>(null)
    var myNetflixTargetSizePx by mutableStateOf(0f)
    var categoryOptions by mutableStateOf<List<Pair<Int, String>>>(emptyList())
    var selectedCategory by mutableStateOf<String?>(null)
    internal var onCategorySelected: ((Int, String?) -> Unit)? = null
    internal var switcher: ((Int) -> Unit)? = null
    fun openCategories(items: List<Pair<Int, String>>, current: String?, onPick: (Int, String?) -> Unit) {
        categoryOptions = items; selectedCategory = current; onCategorySelected = onPick; activeOverlay = "categories"
    }
    fun openTab(index: Int) { switcher?.invoke(index) }
    fun openOverlay(name: String?) { activeOverlay = name }
    fun openCast(ctx: Context) {
        val ok = runCatching { ctx.startActivity(Intent(Settings.ACTION_CAST_SETTINGS)) }.isSuccess
        if (!ok) Toast.makeText(ctx, "No cast devices found on this network", Toast.LENGTH_SHORT).show()
    }
}

class BottomNavActivity : BaseActivity() {
    private lateinit var binding: ActivityBottomNavBinding
    private lateinit var overlayView: ComposeView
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
        ProfileStore.init(this)

        binding = ActivityBottomNavBinding.inflate(layoutInflater)
        setContentView(binding.root)

        TabSignals.activeTab = 0
        TabSignals.activeOverlay = if (NightflixDevice.isTv(this)) "splash" else "profile"
        TabSignals.switcher = { selectTab(it) }
        setupUI()
        binding.root.post { if (!isDestroyed && !isFinishing) PluginRepository.preWarmCatalog(applicationContext) }
    }

    override fun onDestroy() { TabSignals.switcher = null; super.onDestroy() }

    private fun applyOverlayFocusState(hasOverlay: Boolean) {
        if (hasOverlay) {
            binding.container.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            binding.floatingNavBar.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            overlayView.visibility = View.VISIBLE
            overlayView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            overlayView.post { if (!isDestroyed && !isFinishing) overlayView.requestFocus() }
        } else {
            overlayView.visibility = View.GONE
            overlayView.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            binding.container.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            binding.floatingNavBar.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            binding.container.post {
                if (!isDestroyed && !isFinishing) {
                    binding.container.requestFocus()
                    if (TabSignals.activeTab == 0) TabSignals.focusHomeTick++
                }
            }
        }
    }

    private fun setupUI() {
        fm.beginTransaction().apply {
            add(R.id.container, downloadsFragment, "downloads").hide(downloadsFragment)
            add(R.id.container, comingSoonFragment, "coming_soon").hide(comingSoonFragment)
            add(R.id.container, feedFragment, "home")
        }.commit()

        binding.floatingNavBar.setContent {
            FloatingNetflixNavBar(TabSignals.activeTab) { idx ->
                if (idx == 2) startActivity(Intent(this, SearchActivity::class.java)) else selectTab(idx)
            }
        }

        overlayView = ComposeView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = false
        }
        binding.bottomNavLayout.addView(overlayView, FrameLayout.LayoutParams(-1, -1))
        applyOverlayFocusState(TabSignals.activeOverlay != null)

        overlayView.setContent {
            val ov = TabSignals.activeOverlay
            LaunchedEffect(ov) { applyOverlayFocusState(ov != null) }
            when (ov) {
                "splash" -> NetflixIntroSplash { TabSignals.activeOverlay = "profile" }
                "profile" -> WhoIsWatchingOverlay(
                    act = this,
                    targetCenter = TabSignals.myNetflixTargetCenter,
                    targetSizePx = TabSignals.myNetflixTargetSizePx,
                    onManage = { TabSignals.activeOverlay = "manage_profiles" }
                ) { TabSignals.activeOverlay = null }
                "manage_profiles" -> ManageProfilesOverlay(this) { TabSignals.activeOverlay = "profile" }
                "notifications" -> NotificationsSheet(this) { TabSignals.activeOverlay = null }
                "downloads" -> DownloadsSheet(this) { TabSignals.activeOverlay = null }
                "settings" -> ProfileSettingsSheet(this) { TabSignals.activeOverlay = null }
                "categories" -> CategoriesFullScreenOverlay(TabSignals.categoryOptions, TabSignals.selectedCategory, { TabSignals.activeOverlay = null }) { idx, lbl -> TabSignals.activeOverlay = null; TabSignals.onCategorySelected?.invoke(idx, lbl) }
            }
        }
    }

    private fun selectTab(idx: Int) {
        val target = when (idx) {
            0 -> feedFragment
            1 -> { if (!fragmentFirstDisplay[1]) { fragmentFirstDisplay[1] = true; comingSoonFragment.onFirstDisplay() }; TabSignals.newHotTick++; comingSoonFragment }
            3 -> { if (!fragmentFirstDisplay[2]) { fragmentFirstDisplay[2] = true; downloadsFragment.onFirstDisplay() }; TabSignals.myNetflixTick++; downloadsFragment }
            else -> return
        }
        if (activeFragment !== target) { fm.beginTransaction().hide(activeFragment).show(target).commitAllowingStateLoss(); activeFragment = target }
        TabSignals.activeTab = idx
        if (NightflixDevice.isTv(this) && TabSignals.activeOverlay == null) {
            binding.container.post {
                if (!isDestroyed && !isFinishing) {
                    binding.container.requestFocus()
                    if (idx == 0) TabSignals.focusHomeTick++
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val ov = TabSignals.activeOverlay
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACK -> {
                    if (ov == "splash") {
                        TabSignals.activeOverlay = "profile"; return true
                    }
                    if (ov == "manage_profiles") {
                        TabSignals.activeOverlay = "profile"; return true
                    }
                    if (ov != null && ov != "profile") {
                        TabSignals.activeOverlay = null; return true
                    }
                    if (ov == null && TabSignals.activeTab != 0) {
                        selectTab(0); return true
                    }
                }
                KeyEvent.KEYCODE_MENU -> {
                    if (ov == null) {
                        val inNav = currentFocus != null && isDescendantOf(currentFocus!!, binding.floatingNavBar)
                        if (inNav) {
                            binding.container.requestFocus()
                            if (TabSignals.activeTab == 0) TabSignals.focusHomeTick++
                        } else {
                            binding.floatingNavBar.requestFocus()
                            TabSignals.focusNavTick++
                        }
                        return true
                    }
                }
                KeyEvent.KEYCODE_SEARCH -> {
                    if (ov == null) {
                        startActivity(Intent(this, SearchActivity::class.java))
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    val focused = currentFocus
                    if (ov == null && focused != null && isDescendantOf(focused, binding.floatingNavBar)) {
                        if (binding.container.requestFocus(View.FOCUS_UP)) {
                            if (TabSignals.activeTab == 0) TabSignals.focusHomeTick++
                            return true
                        }
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isDescendantOf(view: View, parent: ViewGroup): Boolean {
        var cur: View? = view
        while (cur != null) { if (cur === parent) return true; cur = cur.parent as? View }
        return false
    }

    override fun onAttachFragment(fragment: Fragment) {}
    fun onFeedFragmentViewCreated() { if (!fragmentFirstDisplay[0]) { fragmentFirstDisplay[0] = true; feedFragment.onFirstDisplay() } }
}

@Composable
private fun FloatingNetflixNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val isTv = rememberIsTv()
    val activeProfile = ProfileStore.activeProfile
    val navRequesters = remember { List(4) { FocusRequester() } }
    val navTick = TabSignals.focusNavTick

    LaunchedEffect(navTick) {
        if (navTick > 0) {
            delay(50L)
            val idx = when (selected) { 0 -> 0; 1 -> 1; 3 -> 3; else -> 0 }
            runCatching { navRequesters[idx].requestFocus() }
        }
    }

    Box(
        Modifier.fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.45f to Color(0x78000000),
                    1.0f to Color(0xDB000000)
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = if (isTv) 120.dp else 18.dp, vertical = 10.dp),
        Alignment.Center
    ) {
        Row(
            Modifier.then(if (isTv) Modifier.widthIn(max = 468.dp) else Modifier.fillMaxWidth())
                .height(62.dp)
                .shadow(24.dp, RoundedCornerShape(31.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(31.dp))
                .background(Brush.verticalGradient(listOf(Color(0xE022222A), Color(0xF0121217))))
                .border(
                    0.75.dp,
                    Brush.verticalGradient(listOf(Color(0x42FFFFFF), Color(0x12FFFFFF))),
                    RoundedCornerShape(31.dp)
                )
                .padding(horizontal = 6.dp, vertical = 5.dp),
            Arrangement.SpaceEvenly,
            Alignment.CenterVertically
        ) {
            NavPillItem("Home", selected == 0, navRequesters[0], { onSelect(0) }) { active ->
                Icon(
                    if (active) Icons.Filled.Home else Icons.Outlined.Home,
                    "Home",
                    tint = if (active) Color.White else Color(0xFFA0A0AE),
                    modifier = Modifier.size(23.dp)
                )
            }
            NavPillItem("New & Hot", selected == 1, navRequesters[1], { onSelect(1) }) { active ->
                val tint = if (active) Color.White else Color(0xFFA0A0AE)
                Box(
                    Modifier.size(21.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (active) Color.White else Color.Transparent)
                        .border(1.6.dp, tint, RoundedCornerShape(5.dp)),
                    Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        "New & Hot",
                        tint = if (active) Color.Black else tint,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            NavPillItem("Search", selected == 2, navRequesters[2], { onSelect(2) }) { active ->
                Icon(
                    Icons.Filled.Search,
                    "Search",
                    tint = if (active) Color.White else Color(0xFFA0A0AE),
                    modifier = Modifier.size(23.dp)
                )
            }
            NavPillItem("My Netflix", selected == 3, navRequesters[3], { onSelect(3) }) { active ->
                Box(Modifier.onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    val w = coords.size.width.toFloat(); val h = coords.size.height.toFloat()
                    if (w > 0f && h > 0f) {
                        TabSignals.myNetflixTargetCenter = Offset(pos.x + w / 2f, pos.y + h / 2f)
                        TabSignals.myNetflixTargetSizePx = w
                    }
                }) { ProfileAvatarBox(activeProfile, 23.dp, active, radiusDp = 5.dp) }
            }
        }
    }
}

@Composable
private fun RowScope.NavPillItem(
    label: String,
    active: Boolean,
    focusReq: FocusRequester,
    onClick: () -> Unit,
    icon: @Composable (Boolean) -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.94f
            f -> 1.07f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )
    val pillBg by animateColorAsState(
        targetValue = when {
            f -> Color(0x36FFFFFF)
            active -> Color(0x24FFFFFF)
            else -> Color.Transparent
        },
        animationSpec = tween(180, easing = FastOutSlowInEasing)
    )
    val textColor by animateColorAsState(
        targetValue = if (active || f) Color.White else Color(0xFFA0A0AE),
        animationSpec = tween(160)
    )

    Column(
        Modifier.weight(1f).fillMaxHeight()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(26.dp))
            .background(pillBg)
            .border(if (f) 1.8.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(26.dp))
            .focusRequester(focusReq)
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)) {
                    onClick(); true
                } else false
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        Arrangement.Center,
        Alignment.CenterHorizontally
    ) {
        icon(active || f)
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = if (active || f) FontWeight.Bold else FontWeight.Medium,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun NetflixSmileAvatar(sizeDp: Dp, topColor: Color, botColor: Color, bordered: Boolean = false) {
    Box(
        Modifier.size(sizeDp).clip(RoundedCornerShape(if (sizeDp > 26.dp) 7.dp else 5.dp))
            .background(Brush.linearGradient(listOf(topColor, botColor)))
            .border(if (bordered) 1.5.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(if (sizeDp > 26.dp) 7.dp else 5.dp)),
        Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().padding(sizeDp * 0.18f)) {
            drawCircle(Color.White, size.width * 0.11f, Offset(size.width * 0.28f, size.height * 0.34f))
            drawCircle(Color.White, size.width * 0.11f, Offset(size.width * 0.72f, size.height * 0.34f))
            drawArc(Color.White, 15f, 150f, false, Offset(size.width * 0.14f, size.height * 0.34f), Size(size.width * 0.72f, size.height * 0.44f), style = Stroke(size.width * 0.14f, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun NetflixCastIcon(modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val sw = 1.7.dp.toPx(); val l = 2.dp.toPx(); val t = 3.dp.toPx(); val r = size.width - 2.dp.toPx(); val b = size.height - 3.dp.toPx()
        val p = Path().apply { moveTo(l, b - 8.dp.toPx()); lineTo(l, t); lineTo(r, t); lineTo(r, b); lineTo(l + 10.dp.toPx(), b) }
        drawPath(p, Color.White, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color.White, 1.3.dp.toPx(), Offset(l + 1.dp.toPx(), b - 1.dp.toPx()))
        drawArc(Color.White, -90f, 90f, false, Offset(l - 4.dp.toPx(), b - 5.dp.toPx()), Size(9.dp.toPx(), 9.dp.toPx()), style = Stroke(sw, cap = StrokeCap.Round))
        drawArc(Color.White, -90f, 90f, false, Offset(l - 7.5.dp.toPx(), b - 8.5.dp.toPx()), Size(16.dp.toPx(), 16.dp.toPx()), style = Stroke(sw, cap = StrokeCap.Round))
    }
}

@Composable
fun NetflixDownloadIcon(modifier: Modifier = Modifier.size(21.dp)) {
    Canvas(modifier) {
        val sw = 1.7.dp.toPx(); val mx = size.width / 2f
        drawLine(Color.White, Offset(mx, 2.5.dp.toPx()), Offset(mx, size.height * 0.66f), sw, StrokeCap.Round)
        drawLine(Color.White, Offset(mx - 4.2.dp.toPx(), size.height * 0.46f), Offset(mx, size.height * 0.67f), sw, StrokeCap.Round)
        drawLine(Color.White, Offset(mx + 4.2.dp.toPx(), size.height * 0.46f), Offset(mx, size.height * 0.67f), sw, StrokeCap.Round)
        drawLine(Color.White, Offset(3.dp.toPx(), size.height - 2.5.dp.toPx()), Offset(size.width - 3.dp.toPx(), size.height - 2.5.dp.toPx()), sw, StrokeCap.Round)
    }
}

@Composable
fun NetflixBellIcon(modifier: Modifier = Modifier.size(21.dp), showBadge: Boolean = true) {
    val ctx = LocalContext.current
    val nVer = NotificationReadStore.version
    val pId = ProfileStore.activeProfile.id
    val mVer = PluginRepository.metaVersion
    val tab = TabSignals.activeTab
    val unread = remember(nVer, pId, mVer, tab, showBadge) {
        showBadge && NotificationReadStore.hasUnread(ctx, NotificationReadStore.notificationIds())
    }
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 1.7.dp.toPx(); val mx = size.width / 2f
            val p = Path().apply {
                moveTo(mx - 5.2.dp.toPx(), size.height * 0.72f); lineTo(mx - 5.2.dp.toPx(), size.height * 0.42f)
                cubicTo(mx - 5.2.dp.toPx(), size.height * 0.14f, mx + 5.2.dp.toPx(), size.height * 0.14f, mx + 5.2.dp.toPx(), size.height * 0.42f)
                lineTo(mx + 5.2.dp.toPx(), size.height * 0.72f); lineTo(mx + 7.2.dp.toPx(), size.height * 0.78f); lineTo(mx - 7.2.dp.toPx(), size.height * 0.78f); close()
            }
            drawPath(p, Color.White, style = Stroke(sw, join = StrokeJoin.Round))
            drawArc(Color.White, 0f, 180f, false, Offset(mx - 2.dp.toPx(), size.height * 0.72f), Size(4.dp.toPx(), 3.8.dp.toPx()), style = Stroke(sw, cap = StrokeCap.Round))
        }
        if (unread) {
            Box(Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).size(8.dp).clip(CircleShape).background(Color(0xFFE50914)).border(1.2.dp, Color.Black, CircleShape))
        }
    }
}

@Composable
private fun CategoriesFullScreenOverlay(
    cats: List<Pair<Int, String>>,
    selected: String?,
    onClose: () -> Unit,
    onPick: (Int, String?) -> Unit
) {
    BackHandler(onBack = onClose)
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80L)
        runCatching { initialFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(Color(0xF506060A)).pointerInput(Unit) { detectTapGestures { onClose() } }) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(top = 56.dp, bottom = 112.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "cat_home") {
                val isHome = selected == null
                var f by remember { mutableStateOf(false) }
                Text(
                    "Home",
                    color = if (isHome || f) Color.White else Color(0xFF9E9EA8),
                    fontSize = if (isHome || f) 22.sp else 19.sp,
                    fontWeight = if (isHome || f) FontWeight.ExtraBold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (f) Color(0x2EFFFFFF) else Color.Transparent)
                        .border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .then(if (isHome) Modifier.focusRequester(initialFocus) else Modifier)
                        .onFocusChanged { f = it.isFocused || it.hasFocus }
                        .clickable { onPick(0, null) }
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                )
            }
            items(cats, key = { "c_${it.first}_${it.second}" }) { (i, t) ->
                val isSel = selected.equals(t, true)
                var f by remember { mutableStateOf(false) }
                Text(
                    t,
                    color = if (isSel || f) Color.White else Color(0xFFD0D0DA),
                    fontSize = if (isSel || f) 20.sp else 18.sp,
                    fontWeight = if (isSel || f) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (f) Color(0x2EFFFFFF) else Color.Transparent)
                        .border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .then(if (isSel) Modifier.focusRequester(initialFocus) else Modifier)
                        .onFocusChanged { f = it.isFocused || it.hasFocus }
                        .clickable { onPick(i, t) }
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                )
            }
        }
        var cf by remember { mutableStateOf(false) }
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 26.dp)
                .size(52.dp).clip(CircleShape)
                .background(if (cf) Color(0xFFE50914) else Color.White)
                .border(if (cf) 2.5.dp else 0.dp, if (cf) Color.White else Color.Transparent, CircleShape)
                .onFocusChanged { cf = it.isFocused || it.hasFocus }
                .clickable(onClick = onClose),
            Alignment.Center
        ) { Icon(Icons.Filled.Close, "Close", tint = if (cf) Color.White else Color.Black, modifier = Modifier.size(26.dp)) }
    }
}
