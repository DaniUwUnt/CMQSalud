package cl.duoc.cmqsalud.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.data.AdjuntoUtils
import cl.duoc.cmqsalud.model.AdjuntoDocumento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MiniaturaAdjunto(archivo: AdjuntoDocumento) {
    val context = LocalContext.current
    val miniatura by produceState<Bitmap?>(null, archivo.uri) {
        value = withContext(Dispatchers.IO) { AdjuntoUtils.miniatura(context, archivo.uri, 180) }
    }
    val bitmap = miniatura
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.size(48.dp),
            contentScale = ContentScale.Crop)
    } else {
        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.primary)
    }
}
