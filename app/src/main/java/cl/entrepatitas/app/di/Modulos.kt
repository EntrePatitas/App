package cl.entrepatitas.app.di

import cl.entrepatitas.app.data.dispositivo.Preferencias
import cl.entrepatitas.app.data.dispositivo.ProcesadorImagen
import cl.entrepatitas.app.data.dispositivo.ProveedorUbicacion
import cl.entrepatitas.app.data.dispositivo.SugeridorEtiquetas
import cl.entrepatitas.app.data.remoto.ClienteSupabase
import cl.entrepatitas.app.data.repositorio.AdminRepositoryImpl
import cl.entrepatitas.app.data.repositorio.AuthRepositoryImpl
import cl.entrepatitas.app.data.repositorio.CatalogoRepositoryImpl
import cl.entrepatitas.app.data.repositorio.ChatRepositoryImpl
import cl.entrepatitas.app.data.repositorio.DispositivoRepositoryImpl
import cl.entrepatitas.app.data.repositorio.MatchRepositoryImpl
import cl.entrepatitas.app.data.repositorio.ReporteRepositoryImpl
import cl.entrepatitas.app.domain.casosdeuso.BuscarReportes
import cl.entrepatitas.app.domain.casosdeuso.ConfirmarCoincidencia
import cl.entrepatitas.app.domain.casosdeuso.EditarReporte
import cl.entrepatitas.app.domain.casosdeuso.EnviarMensaje
import cl.entrepatitas.app.domain.casosdeuso.PublicarReporte
import cl.entrepatitas.app.domain.repositorio.AdminRepository
import cl.entrepatitas.app.domain.repositorio.AuthRepository
import cl.entrepatitas.app.domain.repositorio.CatalogoRepository
import cl.entrepatitas.app.domain.repositorio.ChatRepository
import cl.entrepatitas.app.domain.repositorio.DispositivoRepository
import cl.entrepatitas.app.domain.repositorio.MatchRepository
import cl.entrepatitas.app.domain.repositorio.ReporteRepository
import cl.entrepatitas.app.ui.pantallas.admin.DenunciasViewModel
import cl.entrepatitas.app.ui.pantallas.auth.AuthViewModel
import cl.entrepatitas.app.ui.pantallas.chat.ChatViewModel
import cl.entrepatitas.app.ui.pantallas.chat.ChatsViewModel
import cl.entrepatitas.app.ui.pantallas.coincidencias.CoincidenciasViewModel
import cl.entrepatitas.app.ui.pantallas.coincidencias.DetalleCoincidenciaViewModel
import cl.entrepatitas.app.ui.pantallas.mapa.MapaViewModel
import cl.entrepatitas.app.ui.pantallas.perfil.PerfilViewModel
import cl.entrepatitas.app.ui.pantallas.publicar.PublicarViewModel
import cl.entrepatitas.app.ui.pantallas.reporte.DetalleReporteViewModel
import cl.entrepatitas.app.ui.SesionViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

/** Inyección de dependencias con Koin (Informe 2, «Estructura del Código»). */
val modulos = module {
    single { ClienteSupabase.crear() }
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    // Repositorios
    single<AuthRepository> { AuthRepositoryImpl(get(), get()) }
    single<CatalogoRepository> { CatalogoRepositoryImpl(get()) }
    single<ReporteRepository> { ReporteRepositoryImpl(get()) }
    single<MatchRepository> { MatchRepositoryImpl(get()) }
    single<ChatRepository> { ChatRepositoryImpl(get()) }
    single<AdminRepository> { AdminRepositoryImpl(get()) }
    single { DispositivoRepositoryImpl(get()) } bind DispositivoRepository::class

    // Dispositivo
    single { ProveedorUbicacion(androidContext()) }
    single { ProcesadorImagen(androidContext()) }
    single { SugeridorEtiquetas() }
    single { Preferencias(androidContext()) }

    // Casos de uso
    factory { PublicarReporte(get()) }
    factory { EditarReporte(get()) }
    factory { BuscarReportes(get()) }
    factory { ConfirmarCoincidencia(get()) }
    factory { EnviarMensaje(get()) }

    // ViewModels
    viewModelOf(::SesionViewModel)
    viewModelOf(::AuthViewModel)
    viewModelOf(::MapaViewModel)
    viewModel { p -> DetalleReporteViewModel(p.get(), get(), get()) }
    viewModel { p -> PublicarViewModel(p.values.getOrNull(0) as String?, p.values.getOrNull(1) as String?, get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModelOf(::CoincidenciasViewModel)
    viewModel { p -> DetalleCoincidenciaViewModel(p.get(), get(), get(), get()) }
    viewModelOf(::ChatsViewModel)
    viewModel { p -> ChatViewModel(p.get(), get(), get(), get(), get(), get()) }
    viewModelOf(::PerfilViewModel)
    viewModelOf(::DenunciasViewModel)
}
