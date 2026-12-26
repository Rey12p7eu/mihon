package eu.kanade.tachiyomi.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.presentation.components.NestedMenuItem
import eu.kanade.presentation.download.DownloadQueueList
import eu.kanade.presentation.theme.MirzaYomiTokens
import eu.kanade.tachiyomi.data.download.model.Download
import mihon.app.di.appGraph
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Sort
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.roundedfilled.CheckCircle
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Pill
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.presentation.core.screens.EmptyScreen

@Composable
fun DownloadQueueScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DownloadQueueViewModel>()
    val downloadList by viewModel.state.collectAsStateWithLifecycle()
    val downloadCount by remember {
        derivedStateOf { downloadList.sumOf { it.downloads.size } }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    var fabExpanded by remember { mutableStateOf(true) }
    val nestedScrollConnection = remember {
        // All this lines just for fab state :/
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                fabExpanded = available.y >= 0
                return scrollBehavior.nestedScrollConnection.onPreScroll(available, source)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                return scrollBehavior.nestedScrollConnection.onPostScroll(consumed, available, source)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return scrollBehavior.nestedScrollConnection.onPreFling(available)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                return scrollBehavior.nestedScrollConnection.onPostFling(consumed, available)
            }
        }
    }

    Scaffold(
        topBar = {
            AppBar(
                titleContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Unduhan",
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, false),
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (downloadCount > 0) {
                            val pillAlpha = if (isSystemInDarkTheme()) 0.12f else 0.08f
                            Pill(
                                text = "$downloadCount",
                                modifier = Modifier.padding(start = 4.dp),
                                color = MaterialTheme.colorScheme.onBackground
                                    .copy(alpha = pillAlpha),
                                fontSize = 14.sp,
                            )
                        }
                    }
                },
                navigateUp = navigator::pop,
                actions = {
                    if (downloadList.isNotEmpty()) {
                        var sortExpanded by remember { mutableStateOf(false) }
                        val onDismissRequest = { sortExpanded = false }
                        DropdownMenu(
                            expanded = sortExpanded,
                            onDismissRequest = onDismissRequest,
                        ) {
                            NestedMenuItem(
                                text = { Text(text = stringResource(MR.strings.action_order_by_upload_date)) },
                                children = { closeMenu ->
                                    DropdownMenuItem(
                                        text = { Text(text = stringResource(MR.strings.action_newest)) },
                                        onClick = {
                                            viewModel.reorderQueue(
                                                { it.chapter.dateUpload },
                                                true,
                                            )
                                            closeMenu()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(text = stringResource(MR.strings.action_oldest)) },
                                        onClick = {
                                            viewModel.reorderQueue(
                                                { it.chapter.dateUpload },
                                                false,
                                            )
                                            closeMenu()
                                        },
                                    )
                                },
                            )
                            NestedMenuItem(
                                text = { Text(text = stringResource(MR.strings.action_order_by_chapter_number)) },
                                children = { closeMenu ->
                                    DropdownMenuItem(
                                        text = { Text(text = stringResource(MR.strings.action_asc)) },
                                        onClick = {
                                            viewModel.reorderQueue(
                                                { it.chapter.chapterNumber },
                                                false,
                                            )
                                            closeMenu()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(text = stringResource(MR.strings.action_desc)) },
                                        onClick = {
                                            viewModel.reorderQueue(
                                                { it.chapter.chapterNumber },
                                                true,
                                            )
                                            closeMenu()
                                        },
                                    )
                                },
                            )
                        }

                        AppBarActions(
                            listOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_sort),
                                    icon = MaterialSymbols.AutoMirroredRounded.Sort,
                                    onClick = { sortExpanded = true },
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.action_cancel_all),
                                    onClick = { viewModel.clearQueue() },
                                ),
                            ),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        val context = LocalContext.current
        val downloadPreferences = remember { context.appGraph.downloadPreferences }
        val onlyWifi by downloadPreferences.downloadOnlyOverWifi.collectAsState()
        val isRunning by viewModel.isDownloaderRunning.collectAsStateWithLifecycle()
        val completed = downloadList.flatMap { it.downloads }
            .filter { it.status == Download.State.DOWNLOADED }
        val activeSections = downloadList.map { section ->
            section.copy(downloads = section.downloads.filter { it.status != Download.State.DOWNLOADED })
        }.filter { it.downloads.isNotEmpty() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Download,
                    contentDescription = null,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Hanya Wi-Fi",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = onlyWifi,
                    onCheckedChange = { downloadPreferences.downloadOnlyOverWifi.set(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MirzaYomiTokens.Accent,
                        checkedBorderColor = MirzaYomiTokens.Accent,
                    ),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Antrean",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (activeSections.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            if (isRunning) viewModel.pauseDownloads() else viewModel.startDownloads()
                        },
                    ) {
                        Icon(
                            imageVector = if (isRunning) {
                                MaterialSymbols.RoundedFilled.Pause
                            } else {
                                MaterialSymbols.RoundedFilled.PlayArrow
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isRunning) "Jeda semua" else "Lanjutkan",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (activeSections.isEmpty() && completed.isEmpty()) {
                EmptyScreen(
                    stringRes = MR.strings.information_no_downloads,
                    modifier = Modifier.weight(1f),
                )
            } else {
                if (activeSections.isNotEmpty()) {
                    DownloadQueueList(
                        sections = activeSections,
                        lazyListState = rememberLazyListState(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        onReorder = viewModel::reorder,
                        onMove = viewModel::move,
                        onMoveSeries = viewModel::moveSeries,
                        onCancel = { viewModel.cancel(listOf(it)) },
                        onCancelSeries = viewModel::cancelSeries,
                        modifier = Modifier
                            .weight(1f)
                            .nestedScroll(nestedScrollConnection),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (completed.isNotEmpty()) {
                    Text(
                        text = "Selesai",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                    )
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        completed.forEach { download ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = download.manga.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = download.chapter.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = MaterialSymbols.RoundedFilled.CheckCircle,
                                    contentDescription = "Selesai",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
