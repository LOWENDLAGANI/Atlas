package com.atlas.stream.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.data.remote.AdminEpisodeRow
import com.atlas.stream.data.remote.AdminItemRow
import com.atlas.stream.data.remote.AdminSourceRow
import com.atlas.stream.data.remote.AdminUpdateConfig
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.AtlasChoiceChip
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ink
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextPrimary
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary

private val FORMAT_OPTIONS = listOf("AUTO", "MP4", "HLS", "DASH")

private data class EpisodeTarget(val itemId: String, val episode: AdminEpisodeRow)

private data class SourceTarget(val itemId: String?, val episodeId: String?, val source: AdminSourceRow)

/** Admin panel: add, edit and delete titles, episodes and stream sources. */
@Composable
fun AdminScreen(onExit: () -> Unit) {
    val container = rememberContainer()
    val viewModel: AdminViewModel = viewModel(factory = AtlasViewModels.admin(container))

    var openItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var itemEditor by remember { mutableStateOf<AdminItemRow?>(null) }
    var episodeEditor by remember { mutableStateOf<EpisodeTarget?>(null) }
    var sourceEditor by remember { mutableStateOf<SourceTarget?>(null) }
    var deleteCandidate by remember { mutableStateOf<AdminItemRow?>(null) }
    var showChangePassword by remember { mutableStateOf(false) }
    var showUpdateConfig by remember { mutableStateOf(false) }
    var showBulkUpload by remember { mutableStateOf(false) }

    if (showBulkUpload) {
        BulkUploadScreen(
            url = container.webAdminUrl,
            onBack = { showBulkUpload = false },
        )
        return
    }

    BackHandler {
        if (openItemId != null) {
            openItemId = null
        } else {
            onExit()
        }
    }

    ObsidianBackground {
        val openItem = openItemId?.let { id -> viewModel.items.firstOrNull { it.id == id } }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            if (openItem == null) {
                AdminTopBar(
                    title = "Admin panel",
                    onBack = onExit,
                    actions = {
                        GlassIconButton(
                            icon = Icons.Rounded.CloudUpload,
                            contentDescription = "Bulk upload",
                            onClick = { showBulkUpload = true },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.SystemUpdateAlt,
                            contentDescription = "App update settings",
                            onClick = {
                                viewModel.loadUpdateConfig()
                                showUpdateConfig = true
                            },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.Lock,
                            contentDescription = "Change password",
                            onClick = { showChangePassword = true },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Reload catalog",
                            onClick = { viewModel.reload() },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                    },
                )

                MessageBanner(
                    message = viewModel.message,
                    notice = viewModel.notice,
                    onDismiss = viewModel::dismissMessages,
                )

                if (viewModel.loading && viewModel.items.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Champagne)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "add-title") {
                            PrimaryPillButton(
                                text = "Add title",
                                icon = Icons.Rounded.Add,
                                onClick = { itemEditor = AdminItemRow() },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 13.dp),
                            )
                        }

                        if (viewModel.items.isEmpty()) {
                            item(key = "empty") {
                                GlassPanel(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    fillTopAlpha = 0.55f,
                                    fillBottomAlpha = 0.42f,
                                ) {
                                    Column(modifier = Modifier.padding(20.dp)) {
                                        Text(
                                            text = "No titles yet",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Ivory,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Tap Add title to create the first item. Add episodes for series and anime, and a source for every playable video.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                        )
                                    }
                                }
                            }
                        }

                        items(viewModel.items, key = { it.id }) { item ->
                            AdminItemCard(
                                item = item,
                                onOpen = { openItemId = item.id },
                                onEdit = { itemEditor = item },
                                onDelete = { deleteCandidate = item },
                            )
                        }
                    }
                }
            } else {
                val category = runCatching { MediaCategory.valueOf(openItem.category) }.getOrNull()
                AdminTopBar(
                    title = openItem.title,
                    onBack = { openItemId = null },
                    actions = {
                        GlassIconButton(
                            icon = Icons.Rounded.Edit,
                            contentDescription = "Edit title",
                            onClick = { itemEditor = openItem },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete title",
                            onClick = { deleteCandidate = openItem },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                    },
                )

                MessageBanner(
                    message = viewModel.message,
                    notice = viewModel.notice,
                    onDismiss = viewModel::dismissMessages,
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "item-info") {
                        GlassPanel(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            fillTopAlpha = 0.6f,
                            fillBottomAlpha = 0.44f,
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                EyebrowText(category?.label ?: openItem.category)
                                Spacer(Modifier.height(6.dp))
                                val meta = listOfNotNull(
                                    openItem.year?.toString(),
                                    openItem.rating?.let { "★ $it" },
                                    openItem.durationMinutes?.let { "$it min" },
                                    if (openItem.featured) "Featured" else null,
                                ).joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.bodyMedium, color = Champagne)
                                }
                                if (openItem.genres.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = openItem.genres.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                if (openItem.synopsis.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = openItem.synopsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Id: ${openItem.id}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary,
                                )
                            }
                        }
                    }

                    if (openItem.isEpisodic) {
                        item(key = "episodes-header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Episodes (${openItem.episodes.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Ivory,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassPillButton(
                                    text = "Add episode",
                                    icon = Icons.Rounded.Add,
                                    onClick = {
                                        val nextNumber = (openItem.episodes.maxOfOrNull { it.number } ?: 0) + 1
                                        episodeEditor = EpisodeTarget(
                                            itemId = openItem.id,
                                            episode = AdminEpisodeRow(
                                                itemId = openItem.id,
                                                season = openItem.episodes.maxOfOrNull { it.season } ?: 1,
                                                number = nextNumber,
                                            ),
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                )
                            }
                        }

                        if (openItem.episodes.isEmpty()) {
                            item(key = "no-episodes") {
                                Text(
                                    text = "No episodes yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }

                        items(openItem.episodes, key = { "ep-${it.id}" }) { episode ->
                            GlassPanel(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                fillTopAlpha = 0.58f,
                                fillBottomAlpha = 0.44f,
                                borderAlpha = 0.14f,
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "S%02d E%02d · %s".format(episode.season, episode.number, episode.title),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = Ivory,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            episode.durationMinutes?.let { minutes ->
                                                Text(
                                                    text = "$minutes min",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextTertiary,
                                                )
                                            }
                                        }
                                        GlassIconButton(
                                            icon = Icons.Rounded.Edit,
                                            contentDescription = "Edit episode",
                                            onClick = { episodeEditor = EpisodeTarget(openItem.id, episode) },
                                            size = 32.dp,
                                            iconSize = 15.dp,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        GlassIconButton(
                                            icon = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete episode",
                                            onClick = { viewModel.deleteEpisode(episode) },
                                            size = 32.dp,
                                            iconSize = 15.dp,
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    SourcesList(
                                        sources = episode.sources,
                                        onAdd = {
                                            sourceEditor = SourceTarget(
                                                itemId = null,
                                                episodeId = episode.id,
                                                source = AdminSourceRow(episodeId = episode.id),
                                            )
                                        },
                                        onEdit = { source ->
                                            sourceEditor = SourceTarget(null, episode.id, source)
                                        },
                                        onDelete = { viewModel.deleteSource(it) },
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "sources-header") {
                            Text(
                                text = "Sources (${openItem.sources.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ivory,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        item(key = "sources") {
                            SourcesList(
                                sources = openItem.sources,
                                onAdd = {
                                    sourceEditor = SourceTarget(
                                        itemId = openItem.id,
                                        episodeId = null,
                                        source = AdminSourceRow(itemId = openItem.id),
                                    )
                                },
                                onEdit = { source ->
                                    sourceEditor = SourceTarget(openItem.id, null, source)
                                },
                                onDelete = { viewModel.deleteSource(it) },
                            )
                        }
                    }
                }
            }
        }
    }

    itemEditor?.let { item ->
        ItemEditorDialog(
            item = item,
            busy = viewModel.busy,
            onDismiss = { itemEditor = null },
            onSave = { saved ->
                viewModel.saveItem(saved)
                itemEditor = null
            },
        )
    }

    episodeEditor?.let { target ->
        EpisodeEditorDialog(
            episode = target.episode,
            busy = viewModel.busy,
            onDismiss = { episodeEditor = null },
            onSave = { saved ->
                viewModel.saveEpisode(saved)
                episodeEditor = null
            },
        )
    }

    sourceEditor?.let { target ->
        SourceEditorDialog(
            source = target.source,
            busy = viewModel.busy,
            onDismiss = { sourceEditor = null },
            onSave = { saved ->
                viewModel.saveSource(saved)
                sourceEditor = null
            },
        )
    }

    deleteCandidate?.let { item ->
        AdminDialog(
            title = "Delete title?",
            busy = viewModel.busy,
            onDismiss = { deleteCandidate = null },
            onSave = {
                viewModel.deleteItem(item)
                if (openItemId == item.id) openItemId = null
                deleteCandidate = null
            },
            saveLabel = "Delete",
        ) {
            Text(
                text = "This deletes \"${item.title}\", its episodes and its sources. This cannot be undone.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }

    if (showUpdateConfig) {
        UpdateConfigDialog(
            config = viewModel.updateConfig,
            busy = viewModel.busy,
            onDismiss = { showUpdateConfig = false },
            onSave = { config ->
                viewModel.saveUpdateConfig(config) { showUpdateConfig = false }
            },
        )
    }

    if (showChangePassword) {
        ChangePasswordDialog(
            busy = viewModel.busy,
            onDismiss = { showChangePassword = false },
            onChange = { newPassword ->
                viewModel.changePassword(newPassword) { showChangePassword = false }
            },
        )
    }
}

@Composable
private fun AdminTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            icon = Icons.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 42.dp,
            iconSize = 20.dp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = Ivory,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
private fun MessageBanner(
    message: String?,
    notice: String?,
    onDismiss: () -> Unit,
) {
    val text = message ?: notice ?: return
    val isError = message != null
    GlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        fillTopAlpha = 0.62f,
        fillBottomAlpha = 0.5f,
        borderAlpha = 0.14f,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else Champagne,
                modifier = Modifier.weight(1f),
            )
            GlassIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Dismiss message",
                onClick = onDismiss,
                size = 30.dp,
                iconSize = 14.dp,
            )
        }
    }
}

@Composable
private fun AdminItemCard(
    item: AdminItemRow,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        fillTopAlpha = 0.58f,
        fillBottomAlpha = 0.44f,
        onClick = onOpen,
        onClickLabel = "Open ${item.title}",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Ivory,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = listOfNotNull(
                        item.category.lowercase().replaceFirstChar { it.uppercase() },
                        item.year?.toString(),
                        item.episodes.size.takeIf { item.isEpisodic }?.let { "$it episodes" },
                        item.sources.size.takeIf { !item.isEpisodic }?.let { "$it sources" },
                        if (item.featured) "Featured" else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "Edit ${item.title}",
                onClick = onEdit,
                size = 34.dp,
                iconSize = 16.dp,
            )
            Spacer(Modifier.width(6.dp))
            GlassIconButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete ${item.title}",
                onClick = onDelete,
                size = 34.dp,
                iconSize = 16.dp,
            )
        }
    }
}

@Composable
private fun SourcesList(
    sources: List<AdminSourceRow>,
    onAdd: () -> Unit,
    onEdit: (AdminSourceRow) -> Unit,
    onDelete: (AdminSourceRow) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sources.isEmpty()) {
            Text(
                text = "No sources yet. Add a video URL to make this playable.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        sources.forEach { source ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = listOfNotNull(
                            source.label?.takeIf { it.isNotBlank() },
                            source.format,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                        color = Ivory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = source.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassIconButton(
                    icon = Icons.Rounded.Edit,
                    contentDescription = "Edit source",
                    onClick = { onEdit(source) },
                    size = 32.dp,
                    iconSize = 15.dp,
                )
                Spacer(Modifier.width(6.dp))
                GlassIconButton(
                    icon = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete source",
                    onClick = { onDelete(source) },
                    size = 32.dp,
                    iconSize = 15.dp,
                )
            }
        }
        GlassPillButton(
            text = "Add source",
            icon = Icons.Rounded.Add,
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 10.dp),
        )
    }
}

@Composable
private fun AdminDialog(
    title: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    saveLabel: String = "Save",
    saveEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            fillTopAlpha = 0.97f,
            fillBottomAlpha = 0.93f,
            borderAlpha = 0.2f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleLarge, color = Ivory)
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(18.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPillButton(
                        text = "Cancel",
                        icon = Icons.Rounded.Close,
                        onClick = { if (!busy) onDismiss() },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp),
                    )
                    PrimaryPillButton(
                        text = if (busy) "Saving..." else saveLabel,
                        icon = Icons.Rounded.Check,
                        onClick = onSave,
                        enabled = saveEnabled && !busy,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ivory,
            unfocusedTextColor = Ivory,
            disabledTextColor = TextTertiary,
            focusedBorderColor = Champagne,
            unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
            disabledBorderColor = Color.White.copy(alpha = 0.1f),
            focusedLabelColor = Champagne,
            unfocusedLabelColor = TextSecondary,
            disabledLabelColor = TextTertiary,
            cursorColor = Champagne,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
    )
}

@Composable
private fun CategorySelector(selected: String, onSelect: (String) -> Unit) {
    FieldLabel("Category")
    val categories = MediaCategory.entries
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { category ->
                    AtlasChoiceChip(
                        text = category.singular,
                        selected = selected == category.name,
                        onClick = { onSelect(category.name) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink,
                checkedTrackColor = Champagne,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color.White.copy(alpha = 0.12f),
                uncheckedBorderColor = Color.White.copy(alpha = 0.25f),
            ),
        )
    }
}

@Composable
private fun ItemEditorDialog(
    item: AdminItemRow,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (AdminItemRow) -> Unit,
) {
    val isNew = item.id.isBlank()
    var id by remember(item.id) { mutableStateOf(item.id) }
    var title by remember(item.id) { mutableStateOf(item.title) }
    var category by remember(item.id) { mutableStateOf(item.category.ifBlank { MediaCategory.MOVIE.name }) }
    var genres by remember(item.id) { mutableStateOf(item.genres.joinToString(", ")) }
    var synopsis by remember(item.id) { mutableStateOf(item.synopsis) }
    var tagline by remember(item.id) { mutableStateOf(item.tagline.orEmpty()) }
    var year by remember(item.id) { mutableStateOf(item.year?.toString().orEmpty()) }
    var rating by remember(item.id) { mutableStateOf(item.rating?.toString().orEmpty()) }
    var duration by remember(item.id) { mutableStateOf(item.durationMinutes?.toString().orEmpty()) }
    var posterUrl by remember(item.id) { mutableStateOf(item.posterUrl.orEmpty()) }
    var backdropUrl by remember(item.id) { mutableStateOf(item.backdropUrl.orEmpty()) }
    var trailerUrl by remember(item.id) { mutableStateOf(item.trailerUrl.orEmpty()) }
    var introStart by remember(item.id) { mutableStateOf(item.introStartMs?.let { (it / 1000).toString() }.orEmpty()) }
    var introEnd by remember(item.id) { mutableStateOf(item.introEndMs?.let { (it / 1000).toString() }.orEmpty()) }
    var featured by remember(item.id) { mutableStateOf(item.featured) }
    var sortOrder by remember(item.id) { mutableStateOf(item.sortOrder.toString()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AdminDialog(
        title = if (isNew) "New title" else "Edit title",
        busy = busy,
        onDismiss = onDismiss,
        onSave = {
            when {
                id.isBlank() || title.isBlank() -> localError = "Id and title are required"
                year.isNotBlank() && year.trim().toIntOrNull() == null -> localError = "Year must be a whole number"
                rating.isNotBlank() && rating.trim().toDoubleOrNull() == null -> localError = "Rating must be a number from 0 to 10"
                duration.isNotBlank() && duration.trim().toIntOrNull() == null -> localError = "Duration must be a whole number of minutes"
                sortOrder.isNotBlank() && sortOrder.trim().toIntOrNull() == null -> localError = "Sort order must be a whole number"
                introStart.isNotBlank() && introStart.trim().toDoubleOrNull() == null -> localError = "Intro start must be a number of seconds"
                introEnd.isNotBlank() && introEnd.trim().toDoubleOrNull() == null -> localError = "Intro end must be a number of seconds"
                else -> {
                    localError = null
                    onSave(
                        item.copy(
                            id = id.trim(),
                            title = title.trim(),
                            category = category,
                            genres = genres.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                            synopsis = synopsis.trim(),
                            tagline = tagline.trim().ifBlank { null },
                            year = year.trim().toIntOrNull(),
                            rating = rating.trim().toDoubleOrNull(),
                            durationMinutes = duration.trim().toIntOrNull(),
                            posterUrl = posterUrl.trim().ifBlank { null },
                            backdropUrl = backdropUrl.trim().ifBlank { null },
                            trailerUrl = trailerUrl.trim().ifBlank { null },
                            introStartMs = introStart.trim().toDoubleOrNull()?.let { (it * 1000).toLong() },
                            introEndMs = introEnd.trim().toDoubleOrNull()?.let { (it * 1000).toLong() },
                            featured = featured,
                            sortOrder = sortOrder.trim().toIntOrNull() ?: 0,
                        ),
                    )
                }
            }
        },
    ) {
        AdminField(
            label = "Id (for example my-movie-2026)",
            value = id,
            onChange = { id = it },
            enabled = isNew,
        )
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Title", value = title, onChange = { title = it })
        Spacer(Modifier.height(8.dp))
        CategorySelector(selected = category, onSelect = { category = it })
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Genres (comma separated)", value = genres, onChange = { genres = it })
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Synopsis", value = synopsis, onChange = { synopsis = it }, singleLine = false)
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Tagline", value = tagline, onChange = { tagline = it })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminField(
                label = "Year",
                value = year,
                onChange = { year = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
            )
            AdminField(
                label = "Rating (0-10)",
                value = rating,
                onChange = { rating = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminField(
                label = "Duration (min)",
                value = duration,
                onChange = { duration = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
            )
            AdminField(
                label = "Sort order",
                value = sortOrder,
                onChange = { sortOrder = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
            )
        }
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Poster URL",
            value = posterUrl,
            onChange = { posterUrl = it },
            keyboardType = KeyboardType.Uri,
        )
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Backdrop URL",
            value = backdropUrl,
            onChange = { backdropUrl = it },
            keyboardType = KeyboardType.Uri,
        )
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Trailer URL (optional)",
            value = trailerUrl,
            onChange = { trailerUrl = it },
            keyboardType = KeyboardType.Uri,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminField(
                label = "Intro start (s)",
                value = introStart,
                onChange = { introStart = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
            )
            AdminField(
                label = "Intro end (s)",
                value = introEnd,
                onChange = { introEnd = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
            )
        }
        SwitchRow(label = "Featured on home", checked = featured, onChange = { featured = it })
        localError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun EpisodeEditorDialog(
    episode: AdminEpisodeRow,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (AdminEpisodeRow) -> Unit,
) {
    val isNew = episode.id.isBlank()
    var id by remember(episode.id) { mutableStateOf(episode.id) }
    var title by remember(episode.id) { mutableStateOf(episode.title) }
    var season by remember(episode.id) { mutableStateOf(episode.season.toString()) }
    var number by remember(episode.id) { mutableStateOf(episode.number.toString()) }
    var synopsis by remember(episode.id) { mutableStateOf(episode.synopsis) }
    var duration by remember(episode.id) { mutableStateOf(episode.durationMinutes?.toString().orEmpty()) }
    var introStart by remember(episode.id) { mutableStateOf(episode.introStartMs?.let { (it / 1000).toString() }.orEmpty()) }
    var introEnd by remember(episode.id) { mutableStateOf(episode.introEndMs?.let { (it / 1000).toString() }.orEmpty()) }
    var thumbnailUrl by remember(episode.id) { mutableStateOf(episode.thumbnailUrl.orEmpty()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AdminDialog(
        title = if (isNew) "New episode" else "Edit episode",
        busy = busy,
        onDismiss = onDismiss,
        onSave = {
            when {
                id.isBlank() || title.isBlank() -> localError = "Id and title are required"
                season.trim().toIntOrNull() == null || (season.trim().toIntOrNull() ?: 0) < 1 -> localError = "Season must be 1 or more"
                number.trim().toIntOrNull() == null || (number.trim().toIntOrNull() ?: 0) < 1 -> localError = "Episode number must be 1 or more"
                duration.isNotBlank() && duration.trim().toIntOrNull() == null -> localError = "Duration must be a whole number of minutes"
                introStart.isNotBlank() && introStart.trim().toDoubleOrNull() == null -> localError = "Intro start must be a number of seconds"
                introEnd.isNotBlank() && introEnd.trim().toDoubleOrNull() == null -> localError = "Intro end must be a number of seconds"
                else -> {
                    localError = null
                    onSave(
                        episode.copy(
                            id = id.trim(),
                            title = title.trim(),
                            season = season.trim().toInt(),
                            number = number.trim().toInt(),
                            synopsis = synopsis.trim(),
                            durationMinutes = duration.trim().toIntOrNull(),
                            introStartMs = introStart.trim().toDoubleOrNull()?.let { (it * 1000).toLong() },
                            introEndMs = introEnd.trim().toDoubleOrNull()?.let { (it * 1000).toLong() },
                            thumbnailUrl = thumbnailUrl.trim().ifBlank { null },
                        ),
                    )
                }
            }
        },
    ) {
        AdminField(
            label = "Episode id (for example my-series-s01e01)",
            value = id,
            onChange = { id = it },
            enabled = isNew,
        )
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Title", value = title, onChange = { title = it })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminField(
                label = "Season",
                value = season,
                onChange = { season = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
            )
            AdminField(
                label = "Episode number",
                value = number,
                onChange = { number = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
            )
        }
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Synopsis", value = synopsis, onChange = { synopsis = it }, singleLine = false)
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Duration (min)",
            value = duration,
            onChange = { duration = it },
            keyboardType = KeyboardType.Number,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminField(
                label = "Intro start (s)",
                value = introStart,
                onChange = { introStart = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
            )
            AdminField(
                label = "Intro end (s)",
                value = introEnd,
                onChange = { introEnd = it },
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
            )
        }
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Thumbnail URL",
            value = thumbnailUrl,
            onChange = { thumbnailUrl = it },
            keyboardType = KeyboardType.Uri,
        )
        localError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun SourceEditorDialog(
    source: AdminSourceRow,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (AdminSourceRow) -> Unit,
) {
    val isNew = source.id <= 0L
    var url by remember(source.id) { mutableStateOf(source.url) }
    var format by remember(source.id) { mutableStateOf(source.format.ifBlank { "AUTO" }) }
    var label by remember(source.id) { mutableStateOf(source.label.orEmpty()) }
    var sortOrder by remember(source.id) { mutableStateOf(source.sortOrder.toString()) }
    var hostedOnServer by remember(source.id) { mutableStateOf(source.hostedOnServer) }
    var localError by remember { mutableStateOf<String?>(null) }

    AdminDialog(
        title = if (isNew) "New source" else "Edit source",
        busy = busy,
        onDismiss = onDismiss,
        onSave = {
            when {
                url.isBlank() -> localError = "Source URL is required"
                !url.trim().startsWith("http://") && !url.trim().startsWith("https://") ->
                    localError = "Source URL must start with http:// or https://"
                sortOrder.isNotBlank() && sortOrder.trim().toIntOrNull() == null ->
                    localError = "Sort order must be a whole number"
                else -> {
                    localError = null
                    onSave(
                        source.copy(
                            url = url.trim(),
                            format = format,
                            label = label.trim().ifBlank { null },
                            sortOrder = sortOrder.trim().toIntOrNull() ?: 0,
                            hostedOnServer = hostedOnServer,
                        ),
                    )
                }
            }
        },
    ) {
        AdminField(
            label = "Video URL (R2 public link, .mp4 or .m3u8)",
            value = url,
            onChange = { url = it },
            keyboardType = KeyboardType.Uri,
            singleLine = false,
        )
        Spacer(Modifier.height(8.dp))
        FieldLabel("Format")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FORMAT_OPTIONS.forEach { option ->
                AtlasChoiceChip(
                    text = option,
                    selected = format == option,
                    onClick = { format = option },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        AdminField(label = "Label (for example 1080p)", value = label, onChange = { label = it })
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Sort order",
            value = sortOrder,
            onChange = { sortOrder = it },
            keyboardType = KeyboardType.Number,
        )
        SwitchRow(
            label = "Hosted on server (relative URL)",
            checked = hostedOnServer,
            onChange = { hostedOnServer = it },
        )
        localError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun UpdateConfigDialog(
    config: AdminUpdateConfig?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (AdminUpdateConfig) -> Unit,
) {
    val loaded = config != null
    val current = config ?: AdminUpdateConfig()
    var versionName by remember(current) { mutableStateOf(current.latestVersionName) }
    var versionCode by remember(current) { mutableStateOf(current.latestVersionCode.toString()) }
    var updateUrl by remember(current) { mutableStateOf(current.updateUrl) }
    var notes by remember(current) { mutableStateOf(current.notes) }
    var required by remember(current) { mutableStateOf(current.required) }
    var localError by remember { mutableStateOf<String?>(null) }

    AdminDialog(
        title = "App update",
        busy = busy,
        onDismiss = onDismiss,
        saveEnabled = loaded,
        onSave = {
            val code = versionCode.trim().toIntOrNull()
            val url = updateUrl.trim()
            when {
                code == null || code <= 0 -> localError = "Version code must be a positive whole number"
                versionName.isBlank() -> localError = "Version name is required"
                url.isBlank() -> localError = "Update URL is required"
                !url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true) ->
                    localError = "Update URL must start with http:// or https://"
                else -> {
                    localError = null
                    onSave(
                        AdminUpdateConfig(
                            latestVersionCode = code,
                            latestVersionName = versionName.trim(),
                            updateUrl = url,
                            notes = notes.trim(),
                            required = required,
                        ),
                    )
                }
            }
        },
    ) {
        if (!loaded) {
            Text(
                text = "Loading update settings...",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            return@AdminDialog
        }
        Text(
            text = "The app shows this update when its version code is lower than the latest version code. Turn on Required to block the app until the user updates.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(Modifier.height(10.dp))
        AdminField(
            label = "Latest version name (for example 1.1.0)",
            value = versionName,
            onChange = { versionName = it },
        )
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Latest version code (from the release tag)",
            value = versionCode,
            onChange = { versionCode = it },
            keyboardType = KeyboardType.Number,
        )
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "Update URL (APK download or release page)",
            value = updateUrl,
            onChange = { updateUrl = it },
            keyboardType = KeyboardType.Uri,
        )
        Spacer(Modifier.height(8.dp))
        AdminField(
            label = "What is new",
            value = notes,
            onChange = { notes = it },
            singleLine = false,
        )
        SwitchRow(
            label = "Required update (blocks the app)",
            checked = required,
            onChange = { required = it },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (required) {
                "Users must update before they can use the app."
            } else {
                "Users can skip the update and continue."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (required) Champagne else TextSecondary,
        )
        localError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun ChangePasswordDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onChange: (String) -> Unit,
) {
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AdminDialog(
        title = "Change admin password",
        busy = busy,
        onDismiss = onDismiss,
        onSave = {
            when {
                newPassword.length < 8 -> localError = "Password must be at least 8 characters"
                newPassword != confirmPassword -> localError = "The passwords do not match"
                else -> {
                    localError = null
                    onChange(newPassword)
                }
            }
        },
    ) {
        Text(
            text = "The password is saved on the server as a secure hash.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = newPassword,
            onValueChange = {
                newPassword = it
                localError = null
            },
            label = { Text("New password") },
            singleLine = true,
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Ivory,
                unfocusedTextColor = Ivory,
                focusedBorderColor = Champagne,
                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                focusedLabelColor = Champagne,
                unfocusedLabelColor = TextSecondary,
                cursorColor = Champagne,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = {
                confirmPassword = it
                localError = null
            },
            label = { Text("Repeat new password") },
            singleLine = true,
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Ivory,
                unfocusedTextColor = Ivory,
                focusedBorderColor = Champagne,
                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                focusedLabelColor = Champagne,
                unfocusedLabelColor = TextSecondary,
                cursorColor = Champagne,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        localError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
