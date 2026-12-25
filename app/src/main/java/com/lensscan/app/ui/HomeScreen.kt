package com.lensscan.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lensscan.app.core.Reading
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Field
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.ScanArt
import com.lensscan.app.ui.components.SwipeCapsule
import com.lensscan.app.ui.components.bleed
import com.lensscan.app.ui.theme.Bam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private val TileSun = Color(0xFFF5D27A)
private val TileLilac = Color(0xFFC9BEF5)
private val TileMint = Color(0xFFABDCC6)
private val TileRose = Color(0xFFF6B9A6)
private val TileInk = Color(0xFF1B1F1C)

@Composable
fun HomeScreen(nav: Nav, notes: Notes, pick: () -> Unit, pickPdf: () -> Unit) {
    val s = LocalStrings.current
    var find by rememberSaveable { mutableStateOf("") }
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
    val wide = GridItemSpan(2)
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { wide }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Naskh", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        val dark = Bam.palette.dark
                        if (!Bam.style.glass) RoundButton(if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, s.t("الوضع الليلي", "Dark mode"), tint = if (dark) Bam.Coral else Bam.Ink) { Settings.chooseMode(if (dark) "light" else "dark") }
                        RoundButton(Icons.Rounded.Settings, s.t("الإعدادات", "Settings"), tint = Bam.Ink) { nav.open("settings") }
                    }
                    Text(s.greeting(), color = Bam.Greeting, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                    val big = MaterialTheme.typography.displaySmall
                    Text(s.t("ماذا ستصوّر\nاليوم؟", "What will you\nscan today?"), style = big.copy(fontSize = big.fontSize * 1.25f, lineHeight = big.lineHeight * 1.15f), modifier = Modifier.padding(top = 2.dp))
                }
            }
            item { Tile(s.t("من الصور", "From photos"), s.t("صور على هاتفك", "Pictures on your phone"), Icons.Rounded.PhotoLibrary, TileSun, pick) }
            item { Tile(s.t("بطاقة", "ID card"), s.t("الوجهان في ورقة", "Both sides, one sheet"), Icons.Rounded.Badge, TileLilac) { nav.open("camera::card") } }
            item { Tile(s.t("ملف PDF", "PDF file"), s.t("افتحه وعدّل صفحاته", "Open it, change its pages"), Icons.Rounded.UploadFile, TileMint, pickPdf) }
            item { Tile(s.t("توقيعاتي", "Signatures"), s.t("التوقيعات والأختام", "Signatures and stamps"), Icons.Rounded.Draw, TileRose) { nav.open("marks") } }
            if (Store.docs.isEmpty() && Folders.all.isEmpty()) item(span = { wide }) {
                Column(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ScanArt()
                    Text(s.t("لا مستندات بعد", "No documents yet"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 14.dp))
                    Hint(s.t("صوّر ورقة وستخرج كأنها من سكانر", "Photograph a sheet and it comes out as if from a scanner"), Modifier.padding(top = 4.dp))
                }
            } else {
                item(span = { wide }) {
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(folder?.name ?: s.t("مستنداتي", "My documents"), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (folder == null) Text(if (all.isEmpty()) "" else s.docs(all.size), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
                        else if (!shut) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                }
                item(span = { wide }) {
                    Row(Modifier.bleed(20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
                        Chip(s.t("الكل", "All"), folder == null) { Folders.current = "" }
                        Folders.all.forEach { f ->
                            Chip(f.name, folder?.id == f.id, if (f.locked) Icons.Rounded.Lock else Icons.Rounded.Folder) {
                                if (Folders.shut(f.id)) gate { Folders.unlock(f.id); Folders.current = f.id } else Folders.current = f.id
                            }
                        }
                        Chip(s.t("مجلد جديد", "New folder"), false, Icons.Rounded.CreateNewFolder) { adding = true }
                    }
                }
                if (shut) item(span = { wide }) { Locked(Modifier.fillMaxWidth()) { gate { Folders.unlock(folder!!.id) } } }
                if (all.size > 3 || find.isNotEmpty()) item(span = { wide }) { Field(find, s.t("ابحث بالاسم أو بكلمة في الصفحات", "Search names and page text"), icon = Icons.Rounded.Search) { find = it } }
                items(shown, key = { it.id }) { d ->
                    DocCard(d, Modifier.animateItem(), onOpen = { nav.open("doc:${d.id}") }, onName = { naming = d }, onMove = { moving = d }, onMerge = { merging = d }.takeIf { all.size > 1 }) {
                        val undo = Store.delete(d.id)
                        notes.say(s.t("حُذف المستند", "Document deleted"), s.t("تراجع", "Undo"), undo)
                    }
                }
                if (all.isEmpty() && !shut) item(span = { wide }) { Hint(if (folder != null) s.t("المجلد فارغ. صوّر مستندًا الآن، أو انقل إليه بالضغط مطولًا على مستند.", "This folder is empty. Scan something now, or long-press a document to move it here.") else s.t("كل مستنداتك في المجلدات", "All your documents are in folders"), Modifier.fillMaxWidth().padding(24.dp)) }
                if (shown.isEmpty() && all.isNotEmpty()) item(span = { wide }) { Hint(s.t("لا نتيجة في الأسماء ولا في الصفحات", "Nothing found in names or pages"), Modifier.fillMaxWidth().padding(24.dp)) }
            }
        }
        SwipeCapsule(
            s.t("تصوير مستند", "Scan a document"), Icons.Rounded.DocumentScanner,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        ) { nav.open("camera::doc") }
    }
    moving?.let { d -> MoveDialog(d) { moving = null } }
    if (adding) AskDialog(s.t("مجلد جديد", "New folder"), "", s.t("إنشاء", "Create"), { adding = false }) { Folders.current = Folders.add(it) }
    if (retitle && folder != null) AskDialog(s.t("اسم المجلد", "Folder name"), folder.name, s.t("حفظ", "Save"), { retitle = false }) { Folders.rename(folder.id, it) }
    naming?.let { d -> NameDialog(d) { naming = null } }
    merging?.let { d -> MergeSheet(d, all.filter { it.id != d.id && it.pages.isNotEmpty() }, notes) { merging = null } }
}

@Composable
private fun Tile(title: String, sub: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Column(Modifier.height(104.dp).clip(RoundedCornerShape(26.dp)).background(color).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp)) {
        Icon(icon, null, tint = TileInk, modifier = Modifier.size(26.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        Text(title, color = TileInk, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(sub, color = TileInk.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocCard(d: Doc, modifier: Modifier, onOpen: () -> Unit, onName: () -> Unit, onMove: () -> Unit, onMerge: (() -> Unit)?, onDelete: () -> Unit) {
    val s = LocalStrings.current
    var menu by remember { mutableStateOf(false) }
    Column(modifier.clip(RoundedCornerShape(18.dp)).combinedClickable(onLongClick = { menu = true }, onLongClickLabel = s.t("خيارات", "Options"), onClick = onOpen).padding(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).padding(top = 8.dp, start = 4.dp, end = 8.dp)) {
            // A second sheet peeks out behind a document with several pages.
            if (d.pages.size > 1) PagePicture(d.pages[1], Modifier.fillMaxSize().offset(x = 5.dp, y = (-5).dp).rotate(2.5f).shadow(3.dp, RoundedCornerShape(12.dp)), 12.dp)
            PagePicture(d.pages.firstOrNull(), Modifier.fillMaxSize().shadow(6.dp, RoundedCornerShape(12.dp)), 12.dp)
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(s.t("تغيير الاسم", "Rename")) }, { menu = false; onName() }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                DropdownMenuItem({ Text(s.t("نقل إلى مجلد", "Move to a folder")) }, { menu = false; onMove() }, leadingIcon = { Icon(Icons.Rounded.Folder, null) })
                if (onMerge != null) DropdownMenuItem({ Text(s.t("دمج مع مستندات أخرى", "Merge with others")) }, { menu = false; onMerge() }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MergeType, null) })
                DropdownMenuItem({ Text(s.t("حذف", "Delete")) }, { menu = false; onDelete() }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
            }
        }
        Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        Text(s.pages(d.pages.size) + "  ·  " + ago(d.time, s), color = Bam.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

private fun ago(t: Long, s: Strings): String = when {
    DateUtils.isToday(t) -> s.t("اليوم", "Today")
    DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS) -> s.t("أمس", "Yesterday")
    else -> java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate().let { "${it.dayOfMonth}/${it.monthValue}/${it.year}" }
}
