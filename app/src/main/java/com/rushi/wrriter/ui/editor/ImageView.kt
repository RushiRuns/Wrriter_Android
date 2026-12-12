package com.rushi.wrriter.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.rushi.wrriter.domain.markdown.CellAlign
import com.rushi.wrriter.domain.markdown.ImageBlock
import com.rushi.wrriter.domain.markdown.Links
import com.rushi.wrriter.ui.theme.WrriterTheme
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What came of reading a picture. */
sealed interface Picture {
    /** [width] is the picture's own, which may be more than [bitmap] was decoded at. */
    data class Ready(val bitmap: ImageBitmap, val width: Int) : Picture

    data object Missing : Picture
}

/** No wider than [most] pixels, and turned the way its camera held it where Android can tell. */
private fun decode(bytes: ByteArray, most: Int): Picture = runCatching {
    var width = 0
    val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            width = info.size.width
            if (width > most) {
                decoder.setTargetSize(most, maxOf(1, info.size.height * most / width))
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        width = bounds.outWidth
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (width / (inSampleSize * 2) >= most) inSampleSize *= 2
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
    bitmap?.let { Picture.Ready(it.asImageBitmap(), width) }
}.getOrNull() ?: Picture.Missing

/**
 * A picture in its place in the note, at the width and side the desktop gave it.
 * One on the web is not fetched: its address is shown instead. A tap calls
 * [onEdit] to go to the picture's text.
 */
@Composable
fun ImageView(
    image: ImageBlock,
    pictures: MutableMap<String, Picture>,
    read: suspend (path: String) -> ByteArray?,
    onEdit: (cursor: Int) -> Unit,
) {
    val colors = WrriterTheme.colors
    val isWeb = Links.webAddress(image.path) != null
    val screen = LocalContext.current.resources.displayMetrics.widthPixels
    LaunchedEffect(image.path, pictures) {
        if (isWeb || image.path in pictures) return@LaunchedEffect
        val bytes = read(image.path)
        pictures[image.path] = withContext(Dispatchers.Default) {
            if (bytes == null) Picture.Missing else decode(bytes, screen)
        }
    }

    val shape = RoundedCornerShape(8.dp)
    // Inside the address of a web picture, so the button that opens it shows.
    val edit = { onEdit(if (isWeb) image.end - 1 else image.end) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        when (val picture = pictures[image.path]) {
            is Picture.Ready -> {
                // The desktop's pixels are this screen's dp.
                val width = min((image.width ?: picture.width).dp, maxWidth)
                Image(
                    bitmap = picture.bitmap,
                    contentDescription = image.alt.ifEmpty { "Picture" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(
                            when (image.align) {
                                CellAlign.CENTER -> Alignment.TopCenter
                                CellAlign.RIGHT -> Alignment.TopEnd
                                CellAlign.LEFT -> Alignment.TopStart
                            },
                        )
                        .width(width)
                        .aspectRatio(picture.bitmap.width.toFloat() / picture.bitmap.height)
                        .clip(shape)
                        .clickable(onClick = edit),
                )
            }

            else -> {
                val name = image.alt.ifEmpty { image.path.substringAfterLast('/') }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (picture == null && !isWeb) 180.dp else 72.dp)
                        .clip(shape)
                        .background(colors.tile)
                        .clickable(onClick = edit)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val message = when {
                        isWeb -> "Picture on the web: ${image.path}"
                        picture == Picture.Missing -> "Can’t show the picture “$name”"
                        else -> ""
                    }
                    Text(
                        message,
                        style = WrriterTheme.textStyles.ui,
                        color = colors.tx2,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
