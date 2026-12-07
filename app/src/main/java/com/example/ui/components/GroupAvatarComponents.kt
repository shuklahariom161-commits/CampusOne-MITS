package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ui.theme.CampusBlue
import com.example.ui.theme.CampusCyan
import com.example.ui.theme.CampusNavy
import com.example.ui.theme.CampusNavyDeep
import com.example.ui.theme.CampusNavySurfaceDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CropBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

object GroupImageCropMath {
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 5f
    const val CROP_RATIO = 0.84f

    fun baseScale(
        bitmapWidth: Int,
        bitmapHeight: Int,
        cropDiameterPx: Float
    ): Float {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || cropDiameterPx <= 0f) return 1f
        return max(
            cropDiameterPx / bitmapWidth.toFloat(),
            cropDiameterPx / bitmapHeight.toFloat()
        )
    }

    fun maxPanOffsets(
        bitmapWidth: Int,
        bitmapHeight: Int,
        viewportSizePx: Float,
        zoom: Float,
        cropRatio: Float = CROP_RATIO
    ): Pair<Float, Float> {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || viewportSizePx <= 0f) return 0f to 0f
        val safeZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val cropDiameter = viewportSizePx * cropRatio
        val scale = baseScale(bitmapWidth, bitmapHeight, cropDiameter) * safeZoom
        val dispW = bitmapWidth * scale
        val dispH = bitmapHeight * scale
        val maxX = ((dispW - cropDiameter) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH - cropDiameter) / 2f).coerceAtLeast(0f)
        return maxX to maxY
    }

    fun clampOffset(
        offsetX: Float,
        offsetY: Float,
        bitmapWidth: Int,
        bitmapHeight: Int,
        viewportSizePx: Float,
        zoom: Float,
        cropRatio: Float = CROP_RATIO
    ): Pair<Float, Float> {
        val (maxX, maxY) = maxPanOffsets(bitmapWidth, bitmapHeight, viewportSizePx, zoom, cropRatio)
        return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
    }

    fun computeSourceCropRect(
        bitmapWidth: Int,
        bitmapHeight: Int,
        viewportSizePx: Float,
        zoom: Float,
        offsetX: Float,
        offsetY: Float,
        cropRatio: Float = CROP_RATIO
    ): CropBounds {
        if (bitmapWidth <= 0 || bitmapHeight <= 0) return CropBounds(0, 0, 1, 1)
        if (viewportSizePx <= 0f) {
            val side = min(bitmapWidth, bitmapHeight).coerceAtLeast(1)
            return CropBounds(
                left = (bitmapWidth - side) / 2,
                top = (bitmapHeight - side) / 2,
                width = side,
                height = side
            )
        }
        val safeZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val cropDiameter = viewportSizePx * cropRatio
        val effectiveScale = baseScale(bitmapWidth, bitmapHeight, cropDiameter) * safeZoom
        val dispW = bitmapWidth * effectiveScale
        val dispH = bitmapHeight * effectiveScale
        val (clampedX, clampedY) = clampOffset(offsetX, offsetY, bitmapWidth, bitmapHeight, viewportSizePx, safeZoom, cropRatio)

        val srcSide = (cropDiameter / effectiveScale).roundToInt().coerceIn(1, min(bitmapWidth, bitmapHeight))
        val rawLeft = (((dispW - cropDiameter) / 2f - clampedX) / effectiveScale).roundToInt()
        val rawTop = (((dispH - cropDiameter) / 2f - clampedY) / effectiveScale).roundToInt()
        val safeLeft = rawLeft.coerceIn(0, (bitmapWidth - srcSide).coerceAtLeast(0))
        val safeTop = rawTop.coerceIn(0, (bitmapHeight - srcSide).coerceAtLeast(0))

        return CropBounds(
            left = safeLeft,
            top = safeTop,
            width = srcSide,
            height = srcSide
        )
    }
}

suspend fun loadBitmapForGroupCrop(context: Context, uri: Uri): Result<Bitmap> = withContext(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver
        val orientation = runCatching {
            if (uri.scheme == "file") {
                ExifInterface(uri.path.orEmpty()).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } else {
                resolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openBoundsStream = if (uri.scheme == "file") {
            File(uri.path.orEmpty()).inputStream()
        } else {
            resolver.openInputStream(uri)
        } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected image."))
        openBoundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return@withContext Result.failure(IllegalArgumentException("Unsupported or corrupted image file."))
        }

        val maxSide = 1600
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxSide || bounds.outHeight / sampleSize > maxSide) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val openDecodeStream = if (uri.scheme == "file") {
            File(uri.path.orEmpty()).inputStream()
        } else {
            resolver.openInputStream(uri)
        } ?: return@withContext Result.failure(IllegalStateException("Unable to decode selected image."))

        val decoded = openDecodeStream.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image."))

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        val upright = if (!matrix.isIdentity) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } else {
            decoded
        }
        Result.success(upright)
    } catch (e: Exception) {
        Result.failure(IllegalStateException(e.message ?: "Failed to load image for cropping.", e))
    }
}

suspend fun rotateBitmap90(bitmap: Bitmap): Bitmap = withContext(Dispatchers.Default) {
    val matrix = Matrix().apply { postRotate(90f) }
    Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

suspend fun exportCroppedGroupAvatarFile(
    context: Context,
    bitmap: Bitmap,
    viewportSizePx: Float,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    outputSizePx: Int = 512
): Result<File> = withContext(Dispatchers.IO) {
    try {
        val bounds = GroupImageCropMath.computeSourceCropRect(
            bitmapWidth = bitmap.width,
            bitmapHeight = bitmap.height,
            viewportSizePx = viewportSizePx,
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY
        )
        val outBitmap = Bitmap.createBitmap(outputSizePx, outputSizePx, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(outBitmap)
        val srcRect = Rect(bounds.left, bounds.top, bounds.left + bounds.width, bounds.top + bounds.height)
        val dstRect = Rect(0, 0, outputSizePx, outputSizePx)
        canvas.drawBitmap(bitmap, srcRect, dstRect, null)

        val dir = File(context.cacheDir, "group_avatars").apply { mkdirs() }
        val outFile = File(dir, "group_dp_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { stream ->
            outBitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)
        }
        outBitmap.recycle()
        if (!outFile.exists() || outFile.length() <= 0L) {
            return@withContext Result.failure(IllegalStateException("Failed to save cropped group picture."))
        }
        Result.success(outFile)
    } catch (e: Exception) {
        Result.failure(IllegalStateException(e.message ?: "Unable to export cropped group picture.", e))
    }
}

@Composable
fun GroupAvatar(
    groupName: String,
    photoUrl: String? = null,
    photoBase64: String? = null,
    localFile: File? = null,
    isPrivate: Boolean = false,
    size: Dp = 48.dp,
    showEditBadge: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val validLocalFile = remember(localFile?.absolutePath, localFile?.length()) {
        localFile?.takeIf { it.exists() && it.length() > 0L }
    }
    val modelData: Any? = validLocalFile ?: photoUrl?.takeIf { it.isNotBlank() }
    val base64Bitmap = rememberBase64ImageBitmap(if (modelData == null) photoBase64 else null)
    val hasPhoto = modelData != null || base64Bitmap != null

    Box(
        modifier = modifier
            .size(size)
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(CampusNavy, CampusBlue.copy(alpha = 0.85f), CampusCyan.copy(alpha = 0.75f))
                    )
                )
                .border(
                    width = if (hasPhoto) 1.5.dp else 1.dp,
                    color = CampusCyan.copy(alpha = if (hasPhoto) 0.65f else 0.35f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Groups,
                contentDescription = "$groupName default group icon",
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(size * 0.54f)
            )
            if (modelData != null) {
                AsyncImage(
                    model = modelData,
                    contentDescription = "$groupName profile picture",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else if (base64Bitmap != null) {
                Image(
                    bitmap = base64Bitmap,
                    contentDescription = "$groupName profile picture",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }

        if (showEditBadge) {
            Surface(
                shape = CircleShape,
                color = CampusCyan,
                contentColor = CampusNavyDeep,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size * 0.34f).coerceIn(18.dp, 28.dp))
                    .border(1.5.dp, CampusNavySurfaceDark, CircleShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size((size * 0.19f).coerceIn(11.dp, 16.dp))
                    )
                }
            }
        } else if (isPrivate) {
            Surface(
                shape = CircleShape,
                color = CampusNavySurfaceDark,
                contentColor = CampusCyan,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size * 0.34f).coerceIn(16.dp, 22.dp))
                    .border(1.dp, CampusCyan.copy(alpha = 0.5f), CircleShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Private group",
                        modifier = Modifier.size((size * 0.19f).coerceIn(10.dp, 13.dp))
                    )
                }
            }
        }
    }
}

@Composable
fun GroupAvatarCropDialog(
    sourceUri: Uri,
    onCancel: () -> Unit,
    onSaved: (File) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var workingBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(sourceUri) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var zoom by remember(sourceUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(sourceUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(sourceUri) { mutableFloatStateOf(0f) }
    var viewportPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(sourceUri) {
        isLoading = true
        loadBitmapForGroupCrop(context, sourceUri).fold(
            onSuccess = { bmp ->
                workingBitmap = bmp
                zoom = 1f
                offsetX = 0f
                offsetY = 0f
                isLoading = false
            },
            onFailure = { err ->
                isLoading = false
                onError(err.message ?: "Unable to open selected image.")
                onCancel()
            }
        )
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = CampusNavyDeep,
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (!isSaving) onCancel() },
                        modifier = Modifier.size(48.dp).testTag("crop_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel crop", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            "Crop Group Photo",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            "Pinch, drag, rotate or use the slider to frame your DP",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = workingBitmap
                    if (isLoading || bmp == null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(color = CampusCyan)
                            Text("Loading image...", color = Color.White.copy(alpha = 0.8f))
                        }
                    } else {
                        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                        Box(
                            modifier = Modifier
                                .widthIn(max = 440.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black)
                                .onSizeChanged { size ->
                                    viewportPx = min(size.width, size.height)
                                }
                                .pointerInput(bmp, viewportPx) {
                                    detectTransformGestures { _, pan, gestureZoom, _ ->
                                        val nextZoom = (zoom * gestureZoom).coerceIn(
                                            GroupImageCropMath.MIN_ZOOM,
                                            GroupImageCropMath.MAX_ZOOM
                                        )
                                        val (clampedX, clampedY) = GroupImageCropMath.clampOffset(
                                            offsetX = offsetX + pan.x,
                                            offsetY = offsetY + pan.y,
                                            bitmapWidth = bmp.width,
                                            bitmapHeight = bmp.height,
                                            viewportSizePx = viewportPx.toFloat(),
                                            zoom = nextZoom
                                        )
                                        zoom = nextZoom
                                        offsetX = clampedX
                                        offsetY = clampedY
                                    }
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val vp = min(size.width, size.height)
                                val cropDiam = vp * GroupImageCropMath.CROP_RATIO
                                val effectiveScale = GroupImageCropMath.baseScale(bmp.width, bmp.height, cropDiam) * zoom
                                val dispW = bmp.width * effectiveScale
                                val dispH = bmp.height * effectiveScale
                                val (clampedX, clampedY) = GroupImageCropMath.clampOffset(
                                    offsetX, offsetY, bmp.width, bmp.height, vp, zoom
                                )

                                val imgLeft = (size.width - dispW) / 2f + clampedX
                                val imgTop = (size.height - dispH) / 2f + clampedY

                                drawImage(
                                    image = imageBitmap,
                                    dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                                    dstSize = IntSize(dispW.roundToInt().coerceAtLeast(1), dispH.roundToInt().coerceAtLeast(1))
                                )

                                val radius = cropDiam / 2f
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val scrimPath = Path().apply {
                                    fillType = PathFillType.EvenOdd
                                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                                    addOval(
                                        androidx.compose.ui.geometry.Rect(
                                            center.x - radius,
                                            center.y - radius,
                                            center.x + radius,
                                            center.y + radius
                                        )
                                    )
                                }
                                drawPath(path = scrimPath, color = Color.Black.copy(alpha = 0.62f))

                                // Rule-of-thirds subtle guides inside circular boundary
                                val gridColor = Color.White.copy(alpha = 0.22f)
                                val thirdOffset = cropDiam / 6f
                                drawLine(
                                    color = gridColor,
                                    start = Offset(center.x - thirdOffset, center.y - radius * 0.85f),
                                    end = Offset(center.x - thirdOffset, center.y + radius * 0.85f),
                                    strokeWidth = 1.dp.toPx()
                                )
                                drawLine(
                                    color = gridColor,
                                    start = Offset(center.x + thirdOffset, center.y - radius * 0.85f),
                                    end = Offset(center.x + thirdOffset, center.y + radius * 0.85f),
                                    strokeWidth = 1.dp.toPx()
                                )
                                drawLine(
                                    color = gridColor,
                                    start = Offset(center.x - radius * 0.85f, center.y - thirdOffset),
                                    end = Offset(center.x + radius * 0.85f, center.y - thirdOffset),
                                    strokeWidth = 1.dp.toPx()
                                )
                                drawLine(
                                    color = gridColor,
                                    start = Offset(center.x - radius * 0.85f, center.y + thirdOffset),
                                    end = Offset(center.x + radius * 0.85f, center.y + thirdOffset),
                                    strokeWidth = 1.dp.toPx()
                                )

                                drawCircle(
                                    color = CampusCyan,
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = 2.5.dp.toPx())
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    color = CampusNavySurfaceDark,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ZoomIn, contentDescription = null, tint = CampusCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Slider(
                                value = zoom,
                                onValueChange = { nextZoom ->
                                    zoom = nextZoom
                                    workingBitmap?.let { bmp ->
                                        val (cx, cy) = GroupImageCropMath.clampOffset(
                                            offsetX, offsetY, bmp.width, bmp.height, viewportPx.toFloat(), nextZoom
                                        )
                                        offsetX = cx
                                        offsetY = cy
                                    }
                                },
                                valueRange = GroupImageCropMath.MIN_ZOOM..GroupImageCropMath.MAX_ZOOM,
                                colors = SliderDefaults.colors(
                                    thumbColor = CampusCyan,
                                    activeTrackColor = CampusCyan,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                                ),
                                modifier = Modifier.weight(1f).testTag("crop_zoom_slider")
                            )
                            Text(
                                text = "${((zoom * 10f).roundToInt() / 10f)}x",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.End
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                enabled = workingBitmap != null && !isSaving,
                                onClick = {
                                    workingBitmap?.let { bmp ->
                                        scope.launch {
                                            workingBitmap = rotateBitmap90(bmp)
                                            zoom = 1f
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("crop_rotate_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, tint = CampusCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rotate 90°", color = Color.White)
                            }

                            TextButton(
                                enabled = workingBitmap != null && !isSaving,
                                onClick = {
                                    zoom = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                },
                                modifier = Modifier.testTag("crop_reset_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = CampusCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reset", color = Color.White)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCancel,
                                enabled = !isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("crop_cancel_button")
                            ) {
                                Text("Cancel", color = Color.White)
                            }
                            Button(
                                onClick = {
                                    val bmp = workingBitmap ?: return@Button
                                    isSaving = true
                                    scope.launch {
                                        exportCroppedGroupAvatarFile(
                                            context = context,
                                            bitmap = bmp,
                                            viewportSizePx = viewportPx.toFloat(),
                                            zoom = zoom,
                                            offsetX = offsetX,
                                            offsetY = offsetY
                                        ).fold(
                                            onSuccess = { file ->
                                                isSaving = false
                                                onSaved(file)
                                            },
                                            onFailure = { err ->
                                                isSaving = false
                                                onError(err.message ?: "Could not save cropped photo.")
                                            }
                                        )
                                    }
                                },
                                enabled = workingBitmap != null && !isSaving,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CampusCyan,
                                    contentColor = CampusNavyDeep
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("crop_save_button")
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = CampusNavyDeep
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text("Save", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GroupPhotoLightboxDialog(
    groupName: String,
    photoUrl: String?,
    photoBase64: String? = null,
    isPrivate: Boolean,
    canEdit: Boolean,
    onEditPhoto: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black.copy(alpha = 0.94f),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).testTag("group_photo_lightbox_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close group photo", tint = Color.White)
                    }
                    Text(
                        text = groupName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    if (canEdit) {
                        IconButton(
                            onClick = {
                                onDismiss()
                                onEditPhoto()
                            },
                            modifier = Modifier.size(48.dp).testTag("group_photo_lightbox_edit")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit group photo", tint = CampusCyan)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    GroupAvatar(
                        groupName = groupName,
                        photoUrl = photoUrl,
                        photoBase64 = photoBase64,
                        isPrivate = isPrivate,
                        size = 280.dp
                    )
                }
            }
        }
    }
}
