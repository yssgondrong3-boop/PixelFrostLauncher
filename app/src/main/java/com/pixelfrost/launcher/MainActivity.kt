package com.pixelfrost.launcher

import android.app.WallpaperManager
import android.os.Bundle
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.pixelfrost.launcher.apps.AppInfo
import com.pixelfrost.launcher.apps.loadLaunchableApps
import com.pixelfrost.launcher.designsystem.FrostContainer
import com.pixelfrost.launcher.home.HomeEntry
import com.pixelfrost.launcher.home.HomeLayoutStore
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                LauncherScreen()
            }
        }
    }
}

@Composable
private fun LauncherScreen() {
    val context = LocalContext.current
    val hazeState = rememberHazeState()
    val apps by produceState(initialValue = emptyList<AppInfo>()) {
        value = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }
    val appsByPkg = remember(apps) { apps.associateBy { it.packageName } }

    val wallpaper by produceState<ImageBitmap?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            val result = runCatching {
                WallpaperManager.getInstance(context)
                    .drawable
                    ?.toBitmap(width = 720, height = 1600)
                    ?.asImageBitmap()
            }
            result.onFailure { android.util.Log.e("PixelFrost", "wallpaper gagal", it) }
            android.util.Log.i("PixelFrost", "wallpaper kosong=${result.getOrNull() == null}")
            result.getOrNull()
        }
    }

    var stored by remember { mutableStateOf(HomeLayoutStore.loadLayout(context)) }
    var hidden by remember { mutableStateOf(HomeLayoutStore.loadHidden(context)) }
    var showDrawer by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    val displayLayout = remember(apps, stored, hidden) {
        buildLayout(stored, apps, hidden)
    }
    val openFolder = displayLayout
        .filterIsInstance<HomeEntry.Folder>()
        .firstOrNull { it.id == openFolderId }

    val filteredApps = apps.filter {
        it.packageName !in hidden && it.label.contains(query, ignoreCase = true)
    }

    BackHandler(enabled = showDrawer || openFolderId != null) {
        if (openFolderId != null) openFolderId = null else showDrawer = false
    }

    val launch: (String) -> Unit = { packageName ->
        context.packageManager.getLaunchIntentForPackage(packageName)?.let {
            context.startActivity(it)
        }
        showDrawer = false
        openFolderId = null
    }

    val onDrop: (Int, Int) -> Unit = { from, to ->
        val updated = applyDrop(displayLayout, from, to)
        stored = updated
        HomeLayoutStore.saveLayout(context, updated)
    }

    val removeFromFolder: (String, String) -> Unit = { folderId, pkg ->
        val updated: List<HomeEntry> = displayLayout.flatMap { entry: HomeEntry ->
            if (entry is HomeEntry.Folder && entry.id == folderId) {
                val rest = entry.packages.filter { it != pkg }
                if (rest.isEmpty()) {
                    emptyList<HomeEntry>()
                } else {
                    listOf<HomeEntry>(entry.copy(packages = rest))
                }
            } else {
                listOf(entry)
            }
        } + HomeEntry.App(pkg)
        stored = updated
        HomeLayoutStore.saveLayout(context, updated)
    }

    val hideApp: (String) -> Unit = { pkg ->
        hidden = hidden + pkg
        HomeLayoutStore.saveHidden(context, hidden)
    }

    val resetLayout: () -> Unit = {
        stored = emptyList()
        hidden = emptySet()
        HomeLayoutStore.saveLayout(context, emptyList())
        HomeLayoutStore.saveHidden(context, emptySet())
        openFolderId = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -30f) showDrawer = true
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .background(Color(0xFF1B2238)),
        ) {
            wallpaper?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (wallpaper == null) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 80.dp)
                    .size(260.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF378ADD)),
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(220.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF7F77DD)),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 120.dp)
                    .size(200.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1D9E75)),
            )
            }
        }

        HomeGrid(
            entries = displayLayout.take(16),
            appsByPkg = appsByPkg,
            onLaunch = launch,
            onOpenFolder = { openFolderId = it },
            onDrop = onDrop,
        )

        if (showDrawer) {
            FrostContainer(
                hazeState = hazeState,
                cornerRadius = 36.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 12.dp, top = 48.dp, bottom = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = {
                                Text("Cari aplikasi", color = Color.White.copy(alpha = 0.6f))
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.weight(1f),
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = Color.White,
                                focusedContainerColor = Color.White.copy(alpha = 0.12f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.12f),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Reset",
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable(onClick = resetLayout)
                                .padding(8.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(top = 4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            AppTile(
                                app = app,
                                onClick = { launch(app.packageName) },
                                onLongClick = { hideApp(app.packageName) },
                            )
                        }
                    }
                }
            }
        }

        if (openFolder != null) {
            FrostContainer(
                hazeState = hazeState,
                cornerRadius = 36.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 140.dp, bottom = 140.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = openFolder.name,
                            color = Color.White,
                            fontSize = 18.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "Tutup",
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable { openFolderId = null }
                                .padding(8.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(
                            openFolder.packages.mapNotNull { appsByPkg[it] },
                            key = { it.packageName },
                        ) { app ->
                            AppTile(
                                app = app,
                                onClick = { launch(app.packageName) },
                                onLongClick = { removeFromFolder(openFolder.id, app.packageName) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeGrid(
    entries: List<HomeEntry>,
    appsByPkg: Map<String, AppInfo>,
    onLaunch: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onDrop: (Int, Int) -> Unit,
) {
    var cellSize by remember { mutableStateOf(IntSize.Zero) }
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 72.dp, start = 16.dp, end = 16.dp),
    ) {
        entries.chunked(4).forEachIndexed { rowIndex, row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEachIndexed { colIndex, entry ->
                    val index = rowIndex * 4 + colIndex
                    val isDragging = dragIndex == index
                    EntryTile(
                        entry = entry,
                        appsByPkg = appsByPkg,
                        modifier = Modifier
                            .weight(1f)
                            .onSizeChanged { cellSize = it }
                            .zIndex(if (isDragging) 1f else 0f)
                            .offset {
                                if (isDragging) {
                                    IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt())
                                } else {
                                    IntOffset.Zero
                                }
                            }
                            .pointerInput(index, entries) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        dragIndex = index
                                        dragOffset = Offset.Zero
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount
                                    },
                                    onDragEnd = {
                                        val cw = cellSize.width.coerceAtLeast(1)
                                        val ch = cellSize.height.coerceAtLeast(1)
                                        val dc = (dragOffset.x / cw).roundToInt()
                                        val dr = (dragOffset.y / ch).roundToInt()
                                        val target = (index + dr * 4 + dc)
                                            .coerceIn(0, entries.lastIndex)
                                        if (target != index) onDrop(index, target)
                                        dragIndex = null
                                        dragOffset = Offset.Zero
                                    },
                                    onDragCancel = {
                                        dragIndex = null
                                        dragOffset = Offset.Zero
                                    },
                                )
                            },
                        onClick = {
                            when (entry) {
                                is HomeEntry.App -> onLaunch(entry.packageName)
                                is HomeEntry.Folder -> onOpenFolder(entry.id)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryTile(
    entry: HomeEntry,
    appsByPkg: Map<String, AppInfo>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val label = when (entry) {
        is HomeEntry.App -> appsByPkg[entry.packageName]?.label ?: ""
        is HomeEntry.Folder -> entry.name
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (entry) {
            is HomeEntry.App -> PkgIcon(entry.packageName, 56.dp)
            is HomeEntry.Folder -> FolderIcon(entry.packages)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val clickModifier = if (onLongClick == null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .then(clickModifier)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PkgIcon(app.packageName, 56.dp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = app.label,
            color = Color.White,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FolderIcon(packages: List<String>) {
    Column(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .padding(6.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        packages.take(4).chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                pair.forEach { pkg -> PkgIcon(pkg, 20.dp) }
            }
        }
    }
}

@Composable
private fun PkgIcon(packageName: String, iconSize: Dp) {
    val context = LocalContext.current
    val bitmap = remember(packageName) {
        context.packageManager.getApplicationIcon(packageName)
            .toBitmap(width = 144, height = 144)
            .asImageBitmap()
    }
    Image(
        bitmap = bitmap,
        contentDescription = null,
        modifier = Modifier
            .size(iconSize)
            .clip(RoundedCornerShape(iconSize / 4)),
    )
}

private fun applyDrop(layout: List<HomeEntry>, from: Int, to: Int): List<HomeEntry> {
    val list = layout.toMutableList()
    val moving = list[from]
    val target = list[to]

    if (moving is HomeEntry.App && target is HomeEntry.Folder) {
        list.removeAt(from)
        val idx = list.indexOf(target)
        list[idx] = target.copy(packages = target.packages + moving.packageName)
        return list
    }

    if (moving is HomeEntry.App && target is HomeEntry.App) {
        list.removeAt(from)
        val idx = list.indexOf(target)
        list[idx] = HomeEntry.Folder(
            id = System.currentTimeMillis().toString(),
            name = "Folder",
            packages = listOf(target.packageName, moving.packageName),
        )
        return list
    }

    list.removeAt(from)
    list.add(to, moving)
    return list
}

private fun buildLayout(
    stored: List<HomeEntry>,
    apps: List<AppInfo>,
    hidden: Set<String>,
): List<HomeEntry> {
    val usable = apps.map { it.packageName }.filter { it !in hidden }.toSet()
    val result = mutableListOf<HomeEntry>()
    val placed = mutableSetOf<String>()

    for (entry in stored) {
        when (entry) {
            is HomeEntry.App -> {
                if (entry.packageName in usable) {
                    result.add(entry)
                    placed.add(entry.packageName)
                }
            }
            is HomeEntry.Folder -> {
                val pkgs = entry.packages.filter { it in usable }
                placed.addAll(pkgs)
                if (pkgs.size == 1) {
                    result.add(HomeEntry.App(pkgs.first()))
                } else if (pkgs.size > 1) {
                    result.add(entry.copy(packages = pkgs))
                }
            }
        }
    }

    for (app in apps) {
        if (app.packageName in usable && app.packageName !in placed) {
            result.add(HomeEntry.App(app.packageName))
            placed.add(app.packageName)
        }
    }
    return result
}
