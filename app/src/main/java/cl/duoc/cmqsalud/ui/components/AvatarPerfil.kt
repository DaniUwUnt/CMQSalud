package cl.duoc.cmqsalud.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun AvatarPerfil(nombre: String, foto: Bitmap? = null, tamano: Dp = 44.dp) {
    Surface(
        modifier = Modifier.size(tamano),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        if (foto != null) {
            Image(foto.asImageBitmap(), contentDescription = "Foto de perfil", contentScale = ContentScale.Crop)
        } else {
            val iniciales = nombre.trim().split(Regex("\\s+")).take(2)
                .mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
            Box(contentAlignment = Alignment.Center) {
                Text(iniciales, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
