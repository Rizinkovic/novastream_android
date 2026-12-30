package com.songrichard.novastream.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.songrichard.novastream.MainViewModel
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.S
import com.songrichard.novastream.data.DownloadItem
import com.songrichard.novastream.data.SavedFile
import com.songrichard.novastream.engine.AudioMeta
import com.songrichard.novastream.ui.openFile
import com.songrichard.novastream.ui.playAll
import com.songrichard.novastream.ui.shareFile
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t
import java.io.File

/** One saved video or track, as shown in the Videos / Music tabs (a playlist contributes one per file). */
data class LibraryFile(val item: DownloadItem, val file: SavedFile) {
    val title: String
        get() = if (item.files.count { it.isVideo || it.isAudio } == 1) item.title.ifBlank { file.baseName } else file.baseName
}

/** Cover saved with a single track (works offline, unlike the site's thumbnail link which expires). */
@Composable
fun artworkFor(item: DownloadItem): Any? {
    val ctx = LocalContext.current
    val local = remember(item.id, item.status) {
        if (item.audio) File(AudioMeta.metaDir(ctx.filesDir), "${item.id}.jpg").takeIf { it.isFile } else null
    }
    return local ?: item.thumbnail.takeIf { it.isNotBlank() }
}

@Composable
fun PlayAllBar(files: List<LibraryFile>, lang: Lang) {
    val c = Nova.c
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to Icons.Rounded.PlayArrow, true to Icons.Rounded.Shuffle).forEach { (shuffle, icon) ->
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (shuffle) c.cardHi else c.accent)
                    .clickable { playAll(ctx, files.map { it.file }, shuffle, lang) }.padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = if (shuffle) c.text else Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text((if (shuffle) S.shuffle else S.playAll).t(), color = if (shuffle) c.text else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

/** Tap anywhere to play; the menu renames, shares or deletes this one file. */
@Composable
fun LibraryRow(entry: LibraryFile, vm: MainViewModel, lang: Lang, modifier: Modifier = Modifier) {
    val c = Nova.c
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    val f = entry.file
    val art = artworkFor(entry.item)
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).border(1.dp, c.stroke, RoundedCornerShape(16.dp))
            .clickable { openFile(ctx, f, lang) }.padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = if (f.isAudio) 56.dp else 88.dp, height = 56.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(c.accentDark, c.accent))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (f.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.Movie, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(26.dp))
            if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                listOfNotNull(
                    entry.item.artist.takeIf { f.isAudio && it.isNotBlank() && entry.item.files.size == 1 } ?: entry.item.platform.label,
                    f.name.substringAfterLast('.').uppercase(),
                    Fmt.bytes(f.size),
                ).joinToString(" · "),
                color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            Box(Modifier.size(38.dp).clip(CircleShape).clickable { menu = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MoreVert, null, tint = c.muted)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.card) {
                MenuItem(Icons.Rounded.Edit, S.actionRename.t()) { menu = false; renaming = true }
                MenuItem(Icons.Rounded.Share, S.actionShare.t()) { menu = false; shareFile(ctx, f, lang) }
                MenuItem(Icons.Rounded.Delete, S.actionDeleteOne.t(), danger = true) { menu = false; vm.deleteFile(entry.item.id, f.uri) }
            }
        }
    }
    if (renaming) RenameDialog(entry.title, onDismiss = { renaming = false }) { renaming = false; vm.renameFile(entry.item.id, f.uri, it) }
}

@Composable
fun RenameDialog(current: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    val c = Nova.c
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        title = { Text(S.actionRename.t(), color = c.text) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = c.text, unfocusedTextColor = c.text, focusedBorderColor = c.accent, cursorColor = c.accent),
            )
        },
        confirmButton = { TextButton({ onRename(name) }, enabled = name.isNotBlank()) { Text(S.save.t(), color = c.accent) } },
        dismissButton = { TextButton(onDismiss) { Text(S.actionCancel.t(), color = c.muted) } },
    )
}
