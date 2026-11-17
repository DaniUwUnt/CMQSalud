package cl.duoc.cmqsalud.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.duoc.cmqsalud.data.CatalogoRepository
import cl.duoc.cmqsalud.data.OrigenCatalogo
import cl.duoc.cmqsalud.data.ResultadoCatalogo
import cl.duoc.cmqsalud.model.OpcionTipoDocumental
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface CatalogoUiState {
    data object Cargando : CatalogoUiState
    data class Datos(val opciones: List<OpcionTipoDocumental>, val origen: OrigenCatalogo) : CatalogoUiState
    data class Error(val mensaje: String) : CatalogoUiState
}

class CatalogoViewModel(private val repository: CatalogoRepository) : ViewModel() {
    private val _uiState = MutableStateFlow<CatalogoUiState>(CatalogoUiState.Cargando)
    val uiState = _uiState.asStateFlow()
    private var carga: Job? = null

    fun cargar() {
        if (carga?.isActive == true) return
        _uiState.value = CatalogoUiState.Cargando
        carga = viewModelScope.launch {
            _uiState.value = when (val resultado = repository.obtener()) {
                is ResultadoCatalogo.Disponible -> CatalogoUiState.Datos(resultado.opciones, resultado.origen)
                is ResultadoCatalogo.Fallo -> CatalogoUiState.Error(resultado.mensaje)
            }
        }
    }

    fun usarLocal() {
        carga?.cancel()
        val respaldo = repository.catalogoLocal()
        _uiState.value = CatalogoUiState.Datos(respaldo.opciones, respaldo.origen)
    }
}

class CatalogoViewModelFactory(private val repository: CatalogoRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CatalogoViewModel::class.java))
        return CatalogoViewModel(repository) as T
    }
}
