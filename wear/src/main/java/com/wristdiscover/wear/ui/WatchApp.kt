package com.wristdiscover.wear.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ConfirmationDialog
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.LocaleEdition
import com.wristdiscover.core.model.TopicWeight
import com.wristdiscover.core.util.TimeFormat
import com.wristdiscover.wear.ui.theme.WristDiscoverWearTheme
import kotlin.math.abs

private object Routes {
    const val FEED = "feed"
    const val DETAIL = "detail/{storyId}"
    const val SAVED = "saved"
    const val TOPICS = "topics"

    fun detail(id: String) = "detail/$id"
}

private val HeroThumbShape = RoundedCornerShape(14.dp)
private val SideThumbShape = RoundedCornerShape(12.dp)
private val PillShape = RoundedCornerShape(50)

@Composable
fun WristDiscoverWatchApp(vm: WatchViewModel = viewModel()) {
    WristDiscoverWearTheme {
        val state by vm.uiState.collectAsStateWithLifecycle()
        val navController = rememberSwipeDismissableNavController()

        AppScaffold(
            timeText = { TimeText() }
        ) {
            SwipeDismissableNavHost(
                navController = navController,
                startDestination = Routes.FEED
            ) {
                composable(Routes.FEED) {
                    FeedScreen(
                        state = state,
                        onOpenStory = { navController.navigate(Routes.detail(it.id)) },
                        onOpenSaved = { navController.navigate(Routes.SAVED) },
                        onOpenTopics = { navController.navigate(Routes.TOPICS) },
                        onRefresh = { vm.refreshFeed(preferPhone = true) }
                    )
                }

                composable(Routes.DETAIL) { entry ->
                    val storyId = entry.arguments?.getString("storyId").orEmpty()
                    val story = vm.findStory(storyId)
                    if (story != null) {
                        LaunchedEffect(story.id) { vm.loadExcerpt(story) }
                        StoryDetailScreen(
                            story = story,
                            excerpt = state.activeExcerpt,
                            isExcerptLoading = state.isExcerptLoading,
                            onMore = { vm.sendFeedback(story, FeedbackAction.MORE) },
                            onLess = {
                                vm.sendFeedback(story, FeedbackAction.LESS)
                                navController.popBackStack()
                            },
                            onToggleSave = { vm.toggleSave(story) },
                            onOpenOnPhone = { vm.openOnPhone(story) },
                            onBlockSource = {
                                vm.sendFeedback(story, FeedbackAction.BLOCK_SOURCE)
                                navController.popBackStack()
                            }
                        )
                    } else {
                        EmptyInfoScreen("Story unavailable")
                    }
                }

                composable(Routes.SAVED) {
                    SavedScreen(
                        items = state.savedItems,
                        onOpenStory = { navController.navigate(Routes.detail(it.id)) }
                    )
                }

                composable(Routes.TOPICS) {
                    TopicsScreen(
                        state = state,
                        onSyncPhone = { vm.syncWithPhone() },
                        onToggleMute = { vm.toggleMuteTopic(it.topic, it.muted) },
                        onBoost = { vm.boostTopic(it.topic, 1.5) },
                        onSelectEdition = { vm.selectEdition(it) }
                    )
                }
            }

            state.toastMessage?.let { msg ->
                ConfirmationDialog(
                    visible = true,
                    onDismissRequest = { vm.clearToast() },
                    text = { Text(msg, maxLines = 2, textAlign = TextAlign.Center) }
                ) {
                    ConfirmationDialogDefaults.SuccessIcon()
                }
            }
        }
    }
}

@Composable
private fun ArticleThumbnail(
    imageUrl: String,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    maxWidthPx: Int = 360
) {
    val context = LocalContext.current
    val cache = remember(context) { ThumbnailCache.get(context) }
    var bitmap by remember(imageUrl) { mutableStateOf<ImageBitmap?>(cache.getCached(imageUrl)) }

    LaunchedEffect(imageUrl) {
        if (imageUrl.isNotBlank() && bitmap == null) {
            bitmap = cache.load(imageUrl, maxWidthPx = maxWidthPx)
        }
    }

    val currentBitmap = bitmap
    if (currentBitmap != null) {
        Image(
            bitmap = currentBitmap,
            contentDescription = null,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Newspaper,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun FeedScreen(
    state: WatchUiState,
    onOpenStory: (FeedItem) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenTopics: () -> Unit,
    onRefresh: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val cardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val tonalIconColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )

    val trainedCount = state.profile.discoverCardsCapturedCount + state.profile.takeoutItemsImportedCount
    val statusLabel = remember(state.trainerStatus.discoverCardsCaptured, trainedCount, state.isPhoneConnected, state.profile.edition.gl) {
        when {
            state.trainerStatus.discoverCardsCaptured > 0 ->
                "Trained • ${state.trainerStatus.discoverCardsCaptured} cards"
            trainedCount > 0 ->
                "Trained • $trainedCount signals"
            state.isPhoneConnected ->
                "Phone paired"
            else ->
                "Standalone • ${state.profile.edition.gl}"
        }
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 26.dp, start = 8.dp, end = 8.dp, bottom = 24.dp),
        edgeButton = {
            EdgeButton(
                onClick = onRefresh,
                buttonSize = EdgeButtonSize.Small
            ) {
                if (state.isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh")
                    }
                }
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "header", contentType = "header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Discover",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            item(key = "quick_actions", contentType = "actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    IconButton(
                        onClick = onOpenSaved,
                        colors = tonalIconColors,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (state.savedItems.isNotEmpty()) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "Saved",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenTopics,
                        colors = tonalIconColors,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Topics",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (state.items.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    Card(
                        onClick = onRefresh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        colors = cardColors
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (state.isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                Spacer(Modifier.height(6.dp))
                                Text("Tuning your feed...", style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(
                                    text = state.lastError ?: "Tap to load your feed",
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = state.items,
                    key = { _, item -> item.id },
                    contentType = { index, _ -> if (index == 0) "hero" else "story" }
                ) { index, story ->
                    val onClickStory = remember(story.id) { { onOpenStory(story) } }
                    if (index == 0) {
                        HeroStoryCard(
                            story = story,
                            colors = cardColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier.transformedHeight(this, transformationSpec),
                            onClick = onClickStory
                        )
                    } else {
                        CompactStoryCard(
                            story = story,
                            colors = cardColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier.transformedHeight(this, transformationSpec),
                            onClick = onClickStory
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStoryCard(
    story: FeedItem,
    colors: androidx.wear.compose.material3.CardColors,
    transformation: SurfaceTransformation,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = when (story.origin) {
        FeedOrigin.DISCOVER_MIRROR -> MaterialTheme.colorScheme.tertiary
        FeedOrigin.CUSTOM_RSS -> MaterialTheme.colorScheme.secondary
        FeedOrigin.GOOGLE_NEWS_RSS -> MaterialTheme.colorScheme.primary
    }

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
        colors = colors,
        contentPadding = PaddingValues(8.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Fixed-height hero thumbnail keeps scroll geometry stable with zero layout jump
            ArticleThumbnail(
                imageUrl = story.imageUrl,
                maxWidthPx = 360,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(HeroThumbShape)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = story.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            StoryMetaRow(story = story, accent = accent)
        }
    }
}

@Composable
private fun CompactStoryCard(
    story: FeedItem,
    colors: androidx.wear.compose.material3.CardColors,
    transformation: SurfaceTransformation,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = when (story.origin) {
        FeedOrigin.DISCOVER_MIRROR -> MaterialTheme.colorScheme.tertiary
        FeedOrigin.CUSTOM_RSS -> MaterialTheme.colorScheme.secondary
        FeedOrigin.GOOGLE_NEWS_RSS -> MaterialTheme.colorScheme.primary
    }

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
        colors = colors,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = story.title,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                StoryMetaRow(story = story, accent = accent)
            }
            Spacer(Modifier.width(8.dp))
            // Fixed-size side thumbnail for ultra-smooth scrolling and Discover visual feel
            ArticleThumbnail(
                imageUrl = story.imageUrl,
                maxWidthPx = 160,
                modifier = Modifier
                    .size(50.dp)
                    .clip(SideThumbShape)
            )
        }
    }
}

@Composable
private fun StoryMetaRow(story: FeedItem, accent: Color) {
    val sourceText = story.source.ifBlank { "News" }
    val timeText = TimeFormat.relative(story.publishedAtMillis)
    val label = remember(sourceText, timeText) {
        if (timeText.isNotEmpty()) "$sourceText • $timeText" else sourceText
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (story.isSaved) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.Bookmark,
                contentDescription = "Saved",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun TagPill(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .clip(PillShape)
            .background(containerColor)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StoryDetailScreen(
    story: FeedItem,
    excerpt: String,
    isExcerptLoading: Boolean,
    onMore: () -> Unit,
    onLess: () -> Unit,
    onToggleSave: () -> Unit,
    onOpenOnPhone: () -> Unit,
    onBlockSource: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val cardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val showPhoneButton = story.hasDirectUrl

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 28.dp, start = 10.dp, end = 10.dp, bottom = 26.dp),
        edgeButton = {
            if (showPhoneButton) {
                EdgeButton(
                    onClick = onOpenOnPhone,
                    buttonSize = EdgeButtonSize.Small
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Phone")
                    }
                }
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (story.imageUrl.isNotBlank()) {
                item(key = "detail_hero", contentType = "image") {
                    ArticleThumbnail(
                        imageUrl = story.imageUrl,
                        maxWidthPx = 420,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .clip(HeroThumbShape)
                            .transformedHeight(this, transformationSpec)
                    )
                }
            }

            item(key = "detail_header", contentType = "header") {
                Column(modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec)) {
                    Text(
                        text = buildString {
                            append(story.source.ifBlank { "Story" })
                            val t = TimeFormat.relative(story.publishedAtMillis)
                            if (t.isNotEmpty()) append(" • $t")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = story.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (story.matchedTopics.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        TagPill(
                            label = "For you: ${story.matchedTopics.joinToString(", ")}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            item(key = "detail_actions", contentType = "actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    IconButton(
                        onClick = onMore,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (story.feedback == FeedbackAction.MORE) {
                                MaterialTheme.colorScheme.secondary
                            } else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(Icons.Rounded.ThumbUp, contentDescription = "More like this", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onLess,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(Icons.Rounded.ThumbDown, contentDescription = "Less like this", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onToggleSave,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (story.isSaved) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(
                            if (story.isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "Save",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            item(key = "detail_excerpt", contentType = "excerpt") {
                Card(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    colors = cardColors
                ) {
                    if (isExcerptLoading && excerpt.isBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Loading preview...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Text(
                            text = excerpt.ifBlank { "Tap Phone below to read the full article on your device." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (story.source.isNotBlank()) {
                item(key = "detail_hide", contentType = "button") {
                    FilledTonalButton(
                        onClick = onBlockSource,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        icon = { Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text("Hide ${story.source}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedScreen(
    items: List<FeedItem>,
    onOpenStory: (FeedItem) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val cardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 28.dp, start = 8.dp, end = 8.dp, bottom = 24.dp)
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "saved_header", contentType = "header") {
                ListHeader(modifier = Modifier.transformedHeight(this, transformationSpec)) {
                    Text("Saved (${items.size})")
                }
            }
            if (items.isEmpty()) {
                item(key = "saved_empty", contentType = "empty") {
                    Text(
                        text = "Bookmark any story to keep it here offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            } else {
                items(items, key = { it.id }, contentType = { "story" }) { story ->
                    val onClickStory = remember(story.id) { { onOpenStory(story) } }
                    CompactStoryCard(
                        story = story,
                        colors = cardColors,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec),
                        onClick = onClickStory
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicsScreen(
    state: WatchUiState,
    onSyncPhone: () -> Unit,
    onToggleMute: (TopicWeight) -> Unit,
    onBoost: (TopicWeight) -> Unit,
    onSelectEdition: (LocaleEdition) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val cardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    var showEditions by remember { mutableStateOf(false) }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 28.dp, start = 10.dp, end = 10.dp, bottom = 24.dp)
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "topics_header", contentType = "header") {
                ListHeader(modifier = Modifier.transformedHeight(this, transformationSpec)) {
                    Text("Your Interests")
                }
            }

            item(key = "sync_btn", contentType = "button") {
                Button(
                    onClick = onSyncPhone,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                    icon = { Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(if (state.isPhoneConnected) "Sync from Phone" else "Refresh RSS") }
                )
            }

            item(key = "edition_toggle", contentType = "button") {
                FilledTonalButton(
                    onClick = { showEditions = !showEditions },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                    label = { Text("Edition: ${state.profile.edition.id}") }
                )
            }

            if (showEditions) {
                items(LocaleEdition.ALL, key = { "ed_${it.id}" }, contentType = { "edition" }) { ed ->
                    FilledTonalButton(
                        onClick = {
                            onSelectEdition(ed)
                            showEditions = false
                        },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (ed.id == state.profile.localeEditionId) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        label = { Text(ed.label, maxLines = 1) }
                    )
                }
            }

            item(key = "trained_header", contentType = "header") {
                ListHeader(modifier = Modifier.transformedHeight(this, transformationSpec)) {
                    Text("Trained Topics")
                }
            }

            val sortedTopics = state.profile.topics.sortedByDescending { if (it.muted) -999.0 else it.weight }.take(18)
            items(sortedTopics, key = { it.topic }, contentType = { "topic" }) { topic ->
                Card(
                    onClick = { onBoost(topic) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    colors = cardColors
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = topic.topic,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (topic.muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (topic.muted) "Muted" else "Score ${"%.1f".format(abs(topic.weight))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        IconButton(
                            onClick = { onToggleMute(topic) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (topic.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (topic.muted) "Unmute" else "Mute",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyInfoScreen(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
