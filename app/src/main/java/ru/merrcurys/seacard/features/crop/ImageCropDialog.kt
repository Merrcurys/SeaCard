package ru.merrcurys.seacard.features.crop

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.R
import ru.merrcurys.seacard.core.design.CARD_ASPECT_RATIO
import kotlin.math.roundToInt

private val CanvasColor = Color(0xFF090B10)
private val Accent = Color(0xFF96ACFF)

@Composable
internal fun ImageCropDialog(
    imageUri: Uri,
    onCrop: suspend (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var renderer by remember(imageUri) { mutableStateOf<CropRenderer?>(null) }
    val transform = remember(imageUri) { mutableStateOf(CropTransform()) }
    var state by transform
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(imageUri) {
        try {
            renderer = withContext(Dispatchers.IO) {
                CropRenderer(decodeCropImage(context.contentResolver, imageUri))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toast.makeText(context, "Не удалось открыть фото", Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
        Column(
            modifier = Modifier.fillMaxSize().background(CanvasColor).safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(Icons.Default.Close, "Отмена", tint = Color.White)
                }
                Text(
                    "Обложка карты", color = Color.White, fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
                TextButton(
                    onClick = { state = CropTransform() },
                    enabled = !saving && state != CropTransform(),
                    colors = ButtonDefaults.textButtonColors(contentColor = Accent)
                ) { Text("Сбросить") }
            }
            val current = renderer
            if (current == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent)
                }
            } else {
                CropViewport(current, transform, !saving, Modifier.fillMaxWidth().weight(1f))
                CropControls(
                    state = state,
                    saving = saving,
                    onZoom = { state = current.geometry(state).move(state, it) },
                    onTilt = { degrees ->
                        val tilted = state.copy(tilt = degrees)
                        state = current.geometry(tilted).move(tilted, tilted.zoom)
                    },
                    onRotate = { state = state.quarterTurn() },
                    onConfirm = {
                        if (!saving) {
                            saving = true
                            val snapshot = state
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.Default) { current.export(snapshot) }
                                    onCrop(result)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Не удалось обрезать фото", Toast.LENGTH_SHORT).show()
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun CropViewport(
    renderer: CropRenderer,
    transform: MutableState<CropTransform>,
    enabled: Boolean,
    modifier: Modifier
) {
    var state by transform
    var showGrid by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state != CropTransform()) {
            showGrid = true
            delay(550)
        }
        showGrid = false
    }
    val radius = dimensionResource(R.dimen.card_corner_radius)
    Canvas(
        modifier.clipToBounds()
            .semantics { contentDescription = "Карта. Перемещайте фото и меняйте масштаб двумя пальцами" }
            .pointerInput(renderer, enabled) {
                if (!enabled) return@pointerInput
                detectTransformGestures { focus, pan, zoom, _ ->
                    val width = frameWidth(size.width.toFloat(), size.height.toFloat(), density)
                    state = renderer.geometry(state).move(
                        state, state.zoom * zoom, pan.x / width, pan.y / width,
                        (focus.x - size.width / 2f) / width, (focus.y - size.height / 2f) / width
                    )
                }
            }
    ) {
        val width = frameWidth(size.width, size.height, density)
        renderer.draw(drawContext.canvas.nativeCanvas, state, size.width, size.height,
            width, radius.toPx(), density, showGrid)
    }
}

private fun frameWidth(width: Float, height: Float, density: Float) =
    minOf(width - 40 * density, (height - 32 * density) * CARD_ASPECT_RATIO).coerceAtLeast(1f)

@Composable
private fun CropControls(
    state: CropTransform,
    saving: Boolean,
    onZoom: (Float) -> Unit,
    onTilt: (Float) -> Unit,
    onRotate: () -> Unit,
    onConfirm: () -> Unit
) {
    Column(
        Modifier.widthIn(max = 560.dp).fillMaxWidth()
            .background(Color(0xFF16181F), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Двигайте и увеличивайте фото пальцами", color = Color(0xFFBDC2CE), fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Adjustment("Масштаб", state.zoom, 1f..CropGeometry.MAX_ZOOM,
            "${(state.zoom * 100).roundToInt()}%", !saving, onZoom)
        Adjustment("Наклон", state.tilt, -45f..45f,
            "${state.tilt.roundToInt()}°", !saving, onTilt)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onRotate, enabled = !saving,
                modifier = Modifier.height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2D37), contentColor = Color.White)
            ) {
                Icon(Icons.Default.RotateRight, "Повернуть по часовой стрелке")
                Spacer(Modifier.width(6.dp))
                Text("90°", fontSize = 16.sp)
            }
            Button(
                onClick = onConfirm, enabled = !saving,
                modifier = Modifier.weight(1f).height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3454DD), contentColor = Color.White)
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Icon(Icons.Default.Check, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Готово", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Adjustment(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String,
    enabled: Boolean, onChange: (Float) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(80.dp), color = Color.White, fontSize = 14.sp)
        Slider(
            value = value, onValueChange = onChange, valueRange = range, enabled = enabled,
            modifier = Modifier.weight(1f).semantics {
                contentDescription = label
                stateDescription = display
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = Accent, inactiveTrackColor = Color(0xFF40434F)
            )
        )
        Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
            Text(display, fontSize = 14.sp, color = Accent, fontWeight = FontWeight.Medium)
        }
    }
}
