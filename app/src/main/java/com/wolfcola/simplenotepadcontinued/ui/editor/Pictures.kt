package com.wolfcola.simplenotepadcontinued.ui.editor

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.PictureStore
import com.wolfcola.simplenotepadcontinued.data.db.AttachmentEntity
import com.wolfcola.simplenotepadcontinued.ui.common.AppDialog
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import java.io.File

fun fileUri(context: Context, file: File) = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

@Composable
private fun picture(store: PictureStore, name: String, size: Int): Bitmap? =
    produceState<Bitmap?>(null, name, size) { value = store.load(name, size) }.value

/** The pictures of a note as a row of small pictures below the title. */
@Composable
fun PictureStrip(store: PictureStore, pictures: List<AttachmentEntity>, editable: Boolean, onRemove: (AttachmentEntity) -> Unit) {
    if (pictures.isEmpty()) return
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(pictures, key = { _, p -> p.id }) { i, p ->
            val label = stringResource(R.string.picture_number, i + 1, pictures.size)
            val shape = MaterialTheme.shapes.medium
            Box(
                Modifier.size(96.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .clickable(onClickLabel = null, role = Role.Image) { openId = p.id },
            ) { picture(store, p.fileName, 384)?.let { Image(it.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        }
    }
    pictures.firstOrNull { it.id == openId }?.let { p -> PictureViewer(store, p, editable, { openId = null }) { openId = null; onRemove(p) } }
}

/** Full screen. Two fingers or a double touch change the size. */
@Composable
private fun PictureViewer(store: PictureStore, p: AttachmentEntity, editable: Boolean, onClose: () -> Unit, onRemove: () -> Unit) =
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var ask by remember { mutableStateOf(false) }
        val transform = rememberTransformableState { _, zoom, pan, _ ->
            scale = (scale * zoom).coerceIn(1f, 6f)
            offset = if (scale == 1f) Offset.Zero else offset + pan
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            picture(store, p.fileName, PictureStore.MAX_SIZE)?.let {
                Image(
                    it.asImageBitmap(), stringResource(R.string.picture),
                    Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero }) }
                        .transformable(transform)
                        .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
                    contentScale = ContentScale.Fit,
                )
            }
            Row(Modifier.align(Alignment.TopEnd).fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).safeDrawingPadding(), Arrangement.End) {
                val share = stringResource(R.string.share)
                AppIconButton(R.drawable.ic_share, share, {
                    val uri = fileUri(context, store.file(p.fileName))
                    val send = Intent(Intent.ACTION_SEND).setType(context.contentResolver.getType(uri)).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    // Android 17 no longer gives access from the extra alone.
                    send.clipData = android.content.ClipData.newRawUri(null, uri)
                    context.startActivity(Intent.createChooser(send, share))
                }, tint = Color.White)
                if (editable) AppIconButton(R.drawable.ic_delete, stringResource(R.string.delete), { ask = true }, tint = Color.White)
                AppIconButton(R.drawable.ic_close, stringResource(R.string.close), onClose, tint = Color.White)
            }
        }
        if (ask) AppDialog(stringResource(R.string.delete_picture_question), { ask = false }, stringResource(R.string.delete), onRemove) {
            androidx.compose.material3.Text(stringResource(R.string.cannot_undo))
        }
    }
