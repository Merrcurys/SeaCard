package ru.merrcurys.seacard.features.crop

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import ru.merrcurys.seacard.core.utils.CoverBitmapStorage
import ru.merrcurys.seacard.core.utils.createImagePickerChooserIntent
import ru.merrcurys.seacard.data.storage.TemporaryPhotos
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Две стороны карты используют независимые экземпляры выбора и обрезки. */
@Composable
internal fun rememberCoverPicker(photos: TemporaryPhotos, onPicked: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    var cameraName by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cropUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    fun finishCrop() {
        cameraName?.let(photos::discardCamera)
        cameraName = null
        cameraUri = null
        cropUri = null
    }

    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            cropUri = result.data?.data ?: cameraUri
        }
        if (cropUri == null) finishCrop()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        cropUri = uri
    }
    fun openChooser() {
        try {
            val file = photos.cameraFile()
            cameraName = file.name
            val (intent, uri) = createImagePickerChooserIntent(context, file)
            cameraUri = uri
            chooser.launch(intent)
        } catch (_: IOException) {
            finishCrop()
            Toast.makeText(context, "Не удалось создать временный файл", Toast.LENGTH_SHORT).show()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) openChooser() else gallery.launch("image/*")
    }
    cropUri?.let { uri ->
        ImageCropDialog(
            imageUri = uri,
            onCrop = { bitmap ->
                val saved = withContext(Dispatchers.IO) { CoverBitmapStorage.saveCrop(photos, bitmap) }
                if (saved != null) {
                    finishCrop()
                    onPicked(saved)
                } else {
                    Toast.makeText(context, "Не удалось записать фото", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = ::finishCrop
        )
    }

    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openChooser()
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }
}
