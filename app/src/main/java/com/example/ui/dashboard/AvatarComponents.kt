package com.example.ui.dashboard

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.AvatarStorage
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.theme.AsserTheme

/**
 * Returns a click lambda that launches Android's Photo Picker (PickVisualMedia) with zero
 * storage permissions required on Android 13+, falling back to GetContent for images if needed.
 * Logs launch contract, selection, or cancellation cleanly.
 */
@Composable
fun rememberAvatarPickerLauncher(
    onImagePicked: (Uri) -> Unit
): () -> Unit {
    val getContentFallback = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            DiagnosticLogger.log(DiagnosticCategory.AVATAR, "GetContent returned uri scheme=${uri.scheme}")
            onImagePicked(uri)
        } else {
            DiagnosticLogger.log(DiagnosticCategory.AVATAR, "Picker canceled (GetContent returned null)")
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            DiagnosticLogger.log(DiagnosticCategory.AVATAR, "PickVisualMedia returned uri scheme=${uri.scheme}")
            onImagePicked(uri)
        } else {
            DiagnosticLogger.log(DiagnosticCategory.AVATAR, "Picker canceled (PickVisualMedia returned null)")
        }
    }

    return {
        try {
            DiagnosticLogger.log(DiagnosticCategory.AVATAR, "Launching picker: PickVisualMedia(ImageOnly)")
            photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (e: ActivityNotFoundException) {
            DiagnosticLogger.log(
                DiagnosticCategory.AVATAR,
                "PickVisualMedia unavailable (${e.javaClass.simpleName}); falling back to GetContent"
            )
            runCatching { getContentFallback.launch("image/*") }.onFailure { err ->
                DiagnosticLogger.log(
                    DiagnosticCategory.ERROR,
                    "[AVATAR] GetContent fallback failed: ${err.javaClass.simpleName}: ${err.message}"
                )
            }
        } catch (e: Throwable) {
            DiagnosticLogger.log(
                DiagnosticCategory.AVATAR,
                "PickVisualMedia error (${e.javaClass.simpleName}: ${e.message}); falling back to GetContent"
            )
            runCatching { getContentFallback.launch("image/*") }.onFailure { err ->
                DiagnosticLogger.log(
                    DiagnosticCategory.ERROR,
                    "[AVATAR] GetContent fallback failed: ${err.javaClass.simpleName}: ${err.message}"
                )
            }
        }
    }
}

@Composable
fun ProfileAvatarCircle(
    userName: String,
    avatarPath: String,
    avatarUpdatedAt: Long,
    size: Dp = 44.dp,
    borderWidth: Dp = 1.5.dp,
    showStatusDot: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    // Load the small 512x512 local JPEG directly keyed by avatarUpdatedAt so updates ALWAYS
    // refresh immediately in both Header and Settings with zero stale Coil cache.
    val localImageBitmap = remember(avatarPath, avatarUpdatedAt) {
        AvatarStorage.loadAvatarBitmap(avatarPath)?.asImageBitmap()
    }

    val clickableModifier = if (onClick != null) {
        modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    } else {
        modifier
    }

    Box(modifier = clickableModifier) {
        if (localImageBitmap != null) {
            Image(
                bitmap = localImageBitmap,
                contentDescription = "الصورة الشخصية",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .border(borderWidth, MaterialTheme.colorScheme.primary, CircleShape)
            )
        } else {
            Surface(
                modifier = Modifier.size(size),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(borderWidth, MaterialTheme.colorScheme.primary)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = userName.take(1).ifBlank { "آ" },
                        style = if (size >= 52.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (showStatusDot) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.BottomStart)
                    .clip(CircleShape)
                    .background(AsserTheme.colors.surplus)
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
            )
        }
    }
}
