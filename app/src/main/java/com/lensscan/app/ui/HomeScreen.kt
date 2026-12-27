package com.lensscan.app.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lensscan.app.core.Reading
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Field
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.GoButton
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.KeyShape
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.beam
import com.lensscan.app.ui.theme.Tint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(nav: Nav, notes: Notes, pick: () -> Unit) {
    val s = LocalStrings.current
    var find by rememberSaveable { mutableStateOf("") }
    var seeking by rememberSaveable { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Doc?>(null) }
    var merging by remember { mutableStateOf<Doc?>(null) }
    var moving by remember { mutableStateOf<Doc?>(null) }
    var adding by remember { mutableStateOf(false) }
    var retitle by remember { mutableStateOf(false) }
    val gate = rememberGate(notes)
    val folder = Folders.of(Folders.current)
    val shut = folder != null && Folders.shut(folder.id)
    // Papers of a locked folder show only inside it.
    val all = Store.docs.filter { if (folder != null) it.folder == folder.id && !shut else !Folders.isLocked(it) }
    // Looked for in the background, once the typing pauses. Until then the last result stays.
    var hits by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(find.trim(), all) {
        if (find.isBlank()) { hits = null; return@LaunchedEffect }
        delay(200)
        val f = Reading.fold(find.trim())
        snapshotFlow { Texts.state }.collectLatest {
            hits = withContext(Dispatchers.Default) { all.filter { ensureActive(); Reading.fold(it.name).contains(f) || Texts.has(it, f) }.map { it.id }.toSet() }
        }
    }
    val shown = hits?.takeIf { find.isNotBlank() }?.let { h -> all.filter { it.id in h } } ?: all
    val stop = { seeking = false; find = "" }
    BackHandler(seeking, stop)

    val shelf = @Composable { modifier: Modifier, tall: Dp ->
        val wide: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            GridCells.Adaptive(320.dp), modifier, contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // The newest document lies on the glass, the others on the shelf below.
            val top = all.firstOrNull().takeIf { !seeking }
            if (!seeking) item("glass", wide) {
                Glass(Modifier.fillMaxWidth().height(tall)) {
                    if (shut) Locked(Modifier.align(Alignment.Center)) { gate { Folders.unlock(folder!!.id) } }
                    else if (top == null) Empty(if (folder != null) s.t("المجلد فارغ", "This folder is empty") else if (Store.docs.isEmpty()) s.t("لا مستندات بعد", "No documents yet") else s.t("كل مستنداتك في المجلدات", "All your documents are in folders"),
                        if (folder != null) s.t("صوّر مستندًا الآن، أو انقل إليه بالضغط مطولًا على مستند", "Scan something now, or long-press a document to move it here") else s.t("صوّر ورقة وستخرج كأنها من سكانر", "Photograph a sheet and it comes out as if from a scanner"))
                    else OnGlass(top) { menu -> DocMenu(top, all.size > 1, menu, nav, notes, { naming = top }, { moving = top }) { merging = top } }
                }
            }
            if (!seeking && (Store.docs.isNotEmpty() || Folders.all.isNotEmpty())) item("shelf", wide) {
                Column {
                    Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp).heightIn(min = 48.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Text(folder?.name ?: s.t("السجل", "History"), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (folder == null) {
                            if (all.isNotEmpty()) Text(s.docs(all.size), color = Tint.Muted, style = MaterialTheme.typography.bodySmall)
                            RoundButton(Icons.Rounded.CreateNewFolder, s.t("مجلد جديد", "New folder")) { adding = true }
                        } else if (!shut) {
                            RoundButton(if (folder.locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, if (folder.locked) s.t("إلغاء قفل المجلد", "Remove the lock") else s.t("قفل المجلد بالبصمة", "Lock with fingerprint")) {
                                if (folder.locked) { Folders.lock(folder.id, false); notes.say(s.t("أُزيل القفل", "Lock removed")) }
                                else gate { Folders.lock(folder.id, true); notes.say(s.t("يُقفل المجلد عند إغلاق التطبيق أو تركه دقيقة", "The folder locks when the app is closed or left for a minute")) }
                            }
                            RoundButton(Icons.Rounded.Edit, s.t("تغيير اسم المجلد", "Rename folder")) { retitle = true }
                            RoundButton(Icons.Rounded.Delete, s.t("حذف المجلد", "Delete folder")) {
                                notes.say(s.t("حُذف المجلد وبقيت مستنداته", "Folder deleted; its documents stay"), s.t("تراجع", "Undo"), Folders.remove(folder.id))
                            }
                        }
                    }
                    if (Folders.all.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp), Arrangement.spacedBy(8.dp)) {
                        Chip(s.t("الكل", "All"), folder == null) { Folders.current = "" }
                        Folders.all.forEach { f ->
                            Chip(f.name, folder?.id == f.id, if (f.locked) Icons.Rounded.Lock else Icons.Rounded.Folder) {
                                if (Folders.shut(f.id)) gate { Folders.unlock(f.id); Folders.current = f.id } else Folders.current = f.id
                            }
                        }
                    }
                }
            }
            items(if (seeking) shown else shown.drop(1), key = { it.id }) { d ->
                DocCard(d, Modifier.animateItem()) { menu -> DocMenu(d, all.size > 1, menu, nav, notes, { naming = d }, { moving = d }) { merging = d } }
            }
            if (seeking && shown.isEmpty()) item("none", wide) { Hint(s.t("لا نتيجة في الأسماء ولا في الصفحات", "Nothing found in names or pages"), Modifier.fillMaxWidth().padding(32.dp)) }
            else if (!seeking && all.size == 1) item("next", wide) { Hint(s.t("مستنداتك التالية تُرتَّب هنا", "Your next documents line up here"), Modifier.fillMaxWidth().padding(16.dp)) }
        }
    }

    CompositionLocalProvider(LocalOpen provides { nav.open("doc:$it") }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Held sideways, the keys lie beside the glass.
            val low = maxHeight < 520.dp
            val tall = if (low) maxHeight * 0.62f else (maxHeight * 0.36f).coerceAtMost(420.dp)
            Column {
                Head(seeking, find, { find = it }, { seeking = true }, stop) { nav.open("settings") }
                if (low) Row(Modifier.weight(1f)) { shelf(Modifier.weight(1f).fillMaxHeight(), tall); Keys(nav, pick, Modifier.width(330.dp).fillMaxHeight()) }
                else {
                    shelf(Modifier.weight(1f).fillMaxWidth(), tall)
                    if (!seeking) Keys(nav, pick)
                }
            }
        }
    }
    moving?.let { d -> MoveDialog(d) { moving = null } }
    if (adding) AskDialog(s.t("مجلد جديد", "New folder"), "", s.t("إنشاء", "Create"), { adding = false }) { Folders.current = Folders.add(it) }
    if (retitle && folder != null) AskDialog(s.t("اسم المجلد", "Folder name"), folder.name, s.t("حفظ", "Save"), { retitle = false }) { Folders.rename(folder.id, it) }
    naming?.let { d -> NameDialog(d) { naming = null } }
    merging?.let { d -> MergeSheet(d, all.filter { it.id != d.id && it.pages.isNotEmpty() }, notes) { merging = null } }
}

/** Opens a document by its id. */
private val LocalOpen = staticCompositionLocalOf<(String) -> Unit> { {} }

/** The app's name, or the search field in its place. */
@Composable
private fun Head(seeking: Boolean, find: String, onFind: (String) -> Unit, onSeek: () -> Unit, onStop: () -> Unit, onSettings: () -> Unit) = Glass(Modifier.fillMaxWidth()) {
    val s = LocalStrings.current
    Row(Modifier.statusBarsPadding().fillMaxWidth().heightIn(min = 60.dp).padding(start = if (seeking) 8.dp else 20.dp, end = if (seeking) 16.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (seeking) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            RoundButton(Icons.Rounded.Close, s.t("إغلاق البحث", "Close search"), onClick = onStop)
            Field(find, s.t("ابحث بالاسم أو بكلمة في الصفحات", "Search names and page text"), Modifier.focusRequester(focus), Icons.Rounded.Search, onFind)
        } else {
            Text(s.t("نسخ", "Naskh"), Modifier.weight(1f), style = MaterialTheme.typography.displaySmall)
            RoundButton(Icons.Rounded.Search, s.t("بحث", "Search"), onClick = onSeek)
            RoundButton(Icons.Rounded.Settings, s.t("الإعدادات", "Settings"), onClick = onSettings)
        }
    }
}

/** The machine's keys: other ways to bring in a paper, the start button, and what it will do. */
@Composable
private fun Keys(nav: Nav, pick: () -> Unit, modifier: Modifier = Modifier) = Panel(modifier) {
    val s = LocalStrings.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NamedKey(Icons.Rounded.PhotoLibrary, s.t("الصور", "Photos"), Modifier.weight(1f), onClick = pick)
        NamedKey(Icons.Rounded.PictureAsPdf, s.t("أدوات PDF", "PDF tools"), Modifier.weight(1f)) { nav.open("tools") }
        NamedKey(Icons.Rounded.TextFields, s.t("نص بالكاميرا", "Read text"), Modifier.weight(1f)) { nav.open("camera::TEXT") }
        NamedKey(Icons.Rounded.Badge, s.t("بطاقة", "ID card"), Modifier.weight(1f)) { nav.open("camera::CARD") }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        var looks by remember { mutableStateOf(false) }
        Dial(s.t("الفلتر", "Filter"), lookName(Settings.look, s), Alignment.Start, Modifier.weight(1f), { looks = true }) {
            DropdownMenu(looks, { looks = false }) {
                shownLooks.forEach { l -> DropdownMenuItem({ Text(lookName(l, s)) }, { looks = false; Settings.chooseLook(l) }, trailingIcon = if (l == Settings.look) { { Icon(Icons.Rounded.Check, null, tint = Tint.GreenText) } } else null) }
            }
        }
        GoButton(Icons.Rounded.PhotoCamera, s.t("صوّر", "Scan"), s.t("تصوير مستند", "Scan a document")) { nav.open("camera::DOC") }
        Dial(s.t("الالتقاط", "Capture"), if (Settings.auto) s.t("تلقائي", "Auto") else s.t("يدوي", "Manual"), Alignment.End, Modifier.weight(1f), { Settings.chooseAuto(!Settings.auto) })
    }
}

/** What the machine is set to, beside the start button. A tap changes it. */
@Composable
private fun Dial(name: String, value: String, side: Alignment.Horizontal, modifier: Modifier, onClick: () -> Unit, menu: @Composable () -> Unit = {}) = Box(modifier) {
    Column(Modifier.fillMaxWidth().clip(KeyShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp), horizontalAlignment = side) {
        Text(name, color = Tint.Muted, style = MaterialTheme.typography.bodySmall)
        Text(value, color = Tint.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    menu()
}

/** The glass without a paper, only the light on it. */
@Composable
private fun BoxScope.Empty(title: String, text: String) {
    Box(Modifier.matchParentSize().beam { 0.42f })
    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 32.dp, vertical = 36.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Hint(text)
    }
}

/** The newest document on the glass. The light passes over it once and stays. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.OnGlass(d: Doc, menu: @Composable (MutableState<Boolean>) -> Unit) {
    val s = LocalStrings.current
    val open = LocalOpen.current
    val more = remember(d.id) { mutableStateOf(false) }
    var seen by rememberSaveable { mutableStateOf("") }
    val light = remember { Animatable(if (seen == d.id) REST else 0f) }
    LaunchedEffect(d.id) { if (seen != d.id) { light.snapTo(0f); light.animateTo(1.1f, tween(1300)); light.snapTo(0f); light.animateTo(REST, tween(700)); seen = d.id } }
    Column(Modifier.matchParentSize().combinedClickable(onLongClick = { more.value = true }, onLongClickLabel = s.t("خيارات", "Options")) { open(d.id) }) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.TopCenter) {
            PagePicture(d.pages.firstOrNull(), Modifier.padding(top = 10.dp).fillMaxWidth(0.58f).widthIn(max = 260.dp).wrapContentHeight(Alignment.Top, true).aspectRatio(0.72f))
            Box(Modifier.matchParentSize().beam { light.value })
            menu(more)
        }
        Row(Modifier.fillMaxWidth().background(Tint.Glass).padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(d.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about(d, s), color = Tint.OnGlassMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Where the light stays, as a part of the glass. */
private const val REST = 0.66f

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocCard(d: Doc, modifier: Modifier, menu: @Composable (MutableState<Boolean>) -> Unit) {
    val s = LocalStrings.current
    val open = LocalOpen.current
    val more = remember { mutableStateOf(false) }
    DocRow(d, modifier.padding(horizontal = 12.dp).clip(KeyShape).combinedClickable(onLongClick = { more.value = true }, onLongClickLabel = s.t("خيارات", "Options")) { open(d.id) }) {
        Box {
            Box(Modifier.size(44.dp).clip(KeyShape).clickable(role = Role.Button) { more.value = true }.semantics { contentDescription = s.t("خيارات", "Options") }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MoreVert, null, tint = Tint.Muted) }
            menu(more)
        }
    }
}

@Composable
private fun DocMenu(d: Doc, others: Boolean, open: MutableState<Boolean>, nav: Nav, notes: Notes, onName: () -> Unit, onMove: () -> Unit, onMerge: () -> Unit) {
    val s = LocalStrings.current
    val close = { open.value = false }
    DropdownMenu(open.value, close) {
        DropdownMenuItem({ Text(s.t("تغيير الاسم", "Rename")) }, { close(); onName() }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
        DropdownMenuItem({ Text(s.t("نقل إلى مجلد", "Move to a folder")) }, { close(); onMove() }, leadingIcon = { Icon(Icons.Rounded.Folder, null) })
        DropdownMenuItem({ Text(s.t("أدوات PDF", "PDF tools"), style = LocalTextStyle.current.copy(textDirection = TextDirection.Content)) }, { close(); nav.open("tools:${d.id}") }, leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) })
        if (others) DropdownMenuItem({ Text(s.t("دمج مع مستندات أخرى", "Merge with others")) }, { close(); onMerge() }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MergeType, null) })
        DropdownMenuItem({ Text(s.t("حذف", "Delete")) }, { close(); notes.say(s.t("حُذف المستند", "Document deleted"), s.t("تراجع", "Undo"), Store.delete(d.id)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
    }
}

private fun about(d: Doc, s: Strings) = s.pages(d.pages.size) + s.t("، ", ", ") + ago(d.time, s)

/** The day and the hour. */
fun moment(t: Long, s: Strings): String = ago(t, s) + s.t("، ", ", ") + java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { "%d:%02d".format(java.util.Locale.US, it.hour, it.minute) }

private fun ago(t: Long, s: Strings): String = when {
    DateUtils.isToday(t) -> s.t("اليوم", "Today")
    DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS) -> s.t("أمس", "Yesterday")
    else -> java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate().let { "${it.dayOfMonth}/${it.monthValue}/${it.year}" }
}
