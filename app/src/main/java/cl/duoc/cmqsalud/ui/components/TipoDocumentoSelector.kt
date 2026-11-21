package cl.duoc.cmqsalud.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cl.duoc.cmqsalud.data.OrigenCatalogo
import cl.duoc.cmqsalud.model.OpcionTipoDocumental
import cl.duoc.cmqsalud.viewmodel.CatalogoUiState

@Composable
fun TipoDocumentoSelector(
    estado: CatalogoUiState,
    seleccionado: String,
    error: String?,
    opciones: List<OpcionTipoDocumental>,
    tieneServidor: Boolean,
    onSeleccionar: (String) -> Unit,
    onRecargar: () -> Unit,
    onConfigurarServidor: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("Tipo de documento", style = MaterialTheme.typography.titleMedium)
        when (estado) {
            CatalogoUiState.Cargando -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Cargando tipos de documento")
            }
            is CatalogoUiState.Error -> {
                Text(estado.mensaje, color = MaterialTheme.colorScheme.error)
                Text("Catálogo local disponible", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
            }
            is CatalogoUiState.Datos -> {
                Text(
                    if (estado.origen == OrigenCatalogo.API) "Catálogo en línea" else "Catálogo local",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (estado != CatalogoUiState.Cargando) {
            if (opciones.isEmpty()) Text("No hay tipos disponibles para este perfil.")
            Column(Modifier.selectableGroup()) {
                opciones.forEach { opcion ->
                    val nombre = opcion.tipo.nombre
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .selectable(seleccionado == nombre, role = Role.RadioButton) { onSeleccionar(nombre) }
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = seleccionado == nombre, onClick = null)
                        Column {
                            Text(nombre)
                            opcion.descripcion?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (tieneServidor) TextButton(onClick = onRecargar) {
                Text(if (estado is CatalogoUiState.Error) "Reintentar" else "Actualizar catálogo")
            }
        }
        TextButton(onClick = onConfigurarServidor) { Text("Configurar servidor") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
