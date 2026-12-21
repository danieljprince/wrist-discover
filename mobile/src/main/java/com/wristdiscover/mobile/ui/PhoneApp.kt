package com.wristdiscover.mobile.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.LocaleEdition
import com.wristdiscover.core.util.TimeFormat

private val PhoneColorScheme = darkColorScheme(
    primary = Color(0xFF8CCBFF),
    onPrimary = Color(0xFF002E4F),
    primaryContainer = Color(0xFF134873),
    onPrimaryContainer = Color(0xFFCDE7FF),
    secondary = Color(0xFF9BEAC9),
    onSecondary = Color(0xFF003828),
    tertiary = Color(0xFFFFC18A),
    background = Color(0xFF0B0F16),
    surface = Color(0xFF11161F),
    surfaceVariant = Color(0xFF1B2330),
    onSurface = Color(0xFFEEF3FA),
    onSurfaceVariant = Color(0xFFAAB7C9)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WristDiscoverPhoneApp(vm: PhoneViewModel = viewModel()) {
    MaterialTheme(colorScheme = PhoneColorScheme) {
        val state by vm.uiState.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        var tab by remember { mutableIntStateOf(0) }

        LaunchedEffect(state.bannerMessage) {
            state.bannerMessage?.let {
                snackbarHostState.showSnackbar(it)
                vm.dismissBanner()
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("WristDiscover", fontWeight = FontWeight.SemiBold)
                        }
                    },
                    actions = {
                        IconButton(onClick = { vm.syncToWatchNow() }) {
                            if (state.isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Sync, contentDescription = "Sync to Watch")
                            }
                        }
                        IconButton(onClick = { vm.refreshFeed(pushToWatch = true) }) {
                            if (state.isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Feed")
                            }
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Rounded.DynamicFeed, contentDescription = null) },
                        label = { Text("Feed") }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = {
                            vm.refreshSystemStatus()
                            tab = 1
                        },
                        icon = { Icon(Icons.Rounded.Psychology, contentDescription = null) },
                        label = { Text("Trainer") }
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        label = { Text("Interests") }
                    )
                    NavigationBarItem(
                        selected = tab == 3,
                        onClick = { tab = 3 },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        label = { Text("Settings") }
                    )
                }
            }
        ) { padding ->
            when (tab) {
                0 -> FeedTab(state, padding, vm)
                1 -> TrainerTab(state, padding, vm)
                2 -> InterestsTab(state, padding, vm)
                3 -> SettingsTab(state, padding, vm)
            }
        }
    }
}

@Composable
private fun FeedTab(state: PhoneUiState, padding: PaddingValues, vm: PhoneViewModel) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Rounded.Watch,
                            contentDescription = null,
                            tint = if (state.connectedWatches.isNotEmpty()) {
                                MaterialTheme.colorScheme.secondary
                            } else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (state.connectedWatches.isNotEmpty()) {
                                    "Watch paired: ${state.connectedWatches.first()}"
                                } else {
                                    "No Wear OS watch detected"
                                },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${state.profile.topActiveTopics.size} trained topics • ${state.profile.discoverCardsCapturedCount} Discover cards",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    FilledTonalButton(onClick = { vm.syncToWatchNow() }) {
                        Text("Push")
                    }
                }
            }
        }

        if (state.items.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No stories loaded yet.", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { vm.refreshFeed(pushToWatch = true) }) {
                            Text("Fetch Personalized Feed")
                        }
                    }
                }
            }
        } else {
            items(state.items, key = { it.id }) { item ->
                PhoneStoryCard(
                    item = item,
                    onOpen = { vm.openArticle(item) },
                    onMore = { vm.feedbackOnItem(item, FeedbackAction.MORE) },
                    onLess = { vm.feedbackOnItem(item, FeedbackAction.LESS) }
                )
            }
        }
    }
}

@Composable
private fun PhoneStoryCard(
    item: FeedItem,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    onLess: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${item.source.ifBlank { "Story" }} • ${TimeFormat.relative(item.publishedAtMillis)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.origin == FeedOrigin.DISCOVER_MIRROR) {
                        MaterialTheme.colorScheme.tertiary
                    } else MaterialTheme.colorScheme.secondary
                )
                if (item.matchedTopics.isNotEmpty()) {
                    Text(
                        text = item.matchedTopics.first(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (item.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onMore) {
                    Icon(Icons.Rounded.ThumbUp, contentDescription = "More like this", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onLess) {
                    Icon(Icons.Rounded.ThumbDown, contentDescription = "Less like this", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TrainerTab(state: PhoneUiState, padding: PaddingValues, vm: PhoneViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var ytToken by remember { mutableStateOf("") }

    // Immediately re-check Accessibility status when user returns from Android Settings
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                vm.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val takeoutPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importTakeoutUri(uri)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Accessibility Discover Trainer
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (state.accessibilityEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = if (state.accessibilityEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Google Discover Passive Trainer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Whenever you naturally swipe left to Google Discover on your phone, " +
                            "this optional service reads visible headlines and publishers to fine-tune " +
                            "your watch RSS feed automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Status: ${if (state.accessibilityEnabled) "Active" else "Off"} • " +
                            "${state.profile.discoverCardsCapturedCount} cards learned" +
                            if (state.profile.lastTrainedFromDiscoverMillis > 0) {
                                " (${TimeFormat.relative(state.profile.lastTrainedFromDiscoverMillis)})"
                            } else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (!state.accessibilityEnabled) {
                        Spacer(Modifier.height(10.dp))
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    "Seeing \"Restricted setting\"?",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Android blocks Accessibility for sideloaded APKs by default. To unlock:\n" +
                                        "1. Tap \"Open Accessibility\" → tap WristDiscover → dismiss the warning.\n" +
                                        "2. Tap \"Open App Info\" → tap ⋮ (top right) → Allow restricted settings.\n" +
                                        "3. Return to Accessibility and turn WristDiscover ON.\n" +
                                        "(Or via computer: adb shell appops set com.wristdiscover ACCESS_RESTRICTED_SETTINGS allow)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Mirror seen Discover cards to watch", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = state.profile.mirrorDiscoverCards,
                            onCheckedChange = { vm.setMirrorDiscover(it) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.accessibilityEnabled) "Manage Accessibility Service" else "Open Accessibility")
                    }
                    if (!state.accessibilityEnabled) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                val appInfo = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(appInfo)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open App Info (Allow Restricted Settings)")
                        }
                    }
                }
            }
        }

        // 2. Local Google Takeout Import
        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Google Takeout History Import", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Download your own data from takeout.google.com (Discover/Search/Chrome MyActivity.json, " +
                            "MyActivity.html, YouTube watch-history.json, or subscriptions.csv) and import locally. " +
                            "Everything stays on your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Imported so far: ${state.profile.takeoutItemsImportedCount} entries",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = {
                            takeoutPicker.launch(arrayOf("application/json", "text/csv", "text/html", "text/plain", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Choose Takeout File")
                    }
                }
            }
        }

        // 3. Official YouTube Data API v3 Importer
        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(8.dp))
                        Text("YouTube Data API (Optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Google provides YouTube Subscriptions & Liked Videos via youtube.readonly OAuth " +
                            "(watch history is only available through Takeout above). Paste a short-lived OAuth token " +
                            "from your own Google Cloud project or OAuth Playground to import.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ytToken,
                        onValueChange = { ytToken = it },
                        label = { Text("OAuth Access Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            vm.importYouTubeWithToken(ytToken)
                            ytToken = ""
                        },
                        enabled = ytToken.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import Subscriptions & Likes")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InterestsTab(state: PhoneUiState, padding: PaddingValues, vm: PhoneViewModel) {
    var newTopic by remember { mutableStateOf("") }
    var newRss by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTopic,
                    onValueChange = { newTopic = it },
                    label = { Text("Add interest / topic") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = {
                    vm.addManualTopic(newTopic)
                    newTopic = ""
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add topic")
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newRss,
                    onValueChange = { newRss = it },
                    label = { Text("Add custom RSS feed URL") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = {
                    vm.addCustomRss(newRss)
                    newRss = ""
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add RSS")
                }
            }
        }

        if (state.profile.customRssUrls.isNotEmpty()) {
            item {
                Text("Custom RSS Feeds", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.profile.customRssUrls.forEach { url ->
                        AssistChip(
                            onClick = { vm.removeCustomRss(url) },
                            label = { Text(url.removePrefix("https://").removePrefix("http://").take(26)) },
                            trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(14.dp)) }
                        )
                    }
                }
            }
        }

        val blocked = state.profile.publishers.filter { it.blocked }
        if (blocked.isNotEmpty()) {
            item {
                Text("Hidden Publishers", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    blocked.forEach { pub ->
                        AssistChip(
                            onClick = { vm.unblockPublisher(pub.publisher) },
                            label = { Text(pub.publisher) },
                            trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Unblock", modifier = Modifier.size(14.dp)) }
                        )
                    }
                }
            }
        }

        item {
            Text("Learned Topics (${state.profile.topics.size})", style = MaterialTheme.typography.titleSmall)
        }

        items(state.profile.topics, key = { it.topic }) { tw ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tw.topic,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (tw.muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${if (tw.muted) "Muted • " else ""}${"%.1f".format(tw.weight)} • ${tw.sources.joinToString { it.name.take(4) }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    IconButton(onClick = { vm.toggleMuteTopic(tw.topic, tw.muted) }) {
                        Icon(
                            if (tw.muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = if (tw.muted) "Unmute" else "Mute"
                        )
                    }
                    IconButton(onClick = { vm.removeTopic(tw.topic) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(state: PhoneUiState, padding: PaddingValues, vm: PhoneViewModel) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("News Edition & Language", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LocaleEdition.ALL.forEach { ed ->
                            FilterChip(
                                selected = ed.id == state.profile.localeEditionId,
                                onClick = { vm.selectEdition(ed) },
                                label = { Text(ed.label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Max stories on watch: ${state.profile.maxWatchItems}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = state.profile.maxWatchItems.toFloat(),
                        onValueChange = { vm.updateMaxWatchItems(it.toInt()) },
                        valueRange = 10f..40f,
                        steps = 5
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Background sync interval: every ${state.profile.refreshIntervalHours}h", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = state.profile.refreshIntervalHours.toFloat(),
                        onValueChange = { vm.updateRefreshInterval(it.toInt()) },
                        valueRange = 1f..12f,
                        steps = 10
                    )
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { vm.resetProfile() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset Interest Profile & Cache")
            }
        }

        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Trainer Activity Log", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    if (state.debugLogs.isEmpty()) {
                        Text(
                            "No events yet. Browse Discover with the Trainer enabled or import Takeout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.debugLogs.take(15).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
