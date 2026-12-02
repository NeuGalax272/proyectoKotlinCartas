package poker.motor

import poker.modelo.Accion
import poker.modelo.Calle
import poker.modelo.Carta
import poker.modelo.EstadoJugador
import poker.modelo.GeneradorDeMazo
import poker.modelo.Jugador
import poker.modelo.MazoAleatorio
import poker.modelo.Variante
import poker.variantes.ConfiguracionPartida
import poker.variantes.ReglasVariante
import poker.variantes.TipoAporte
import poker.variantes.PorcionEvaluada

class MotorDeJuego(
    private val reglas: Map<Variante, ReglasVariante>,
    private val calculadorDeBotes: CalculadorDeBotes = CalculadorDeBotes()
) {

    fun reglasPara(variante: Variante): ReglasVariante =
        reglas[variante] ?: error("Variante no soportada: $variante")

    /**
     * Devuelve las fichas iniciales a quien se quedó sin ellas (o a todos si [todos] es true).
     * Es el único lugar donde se crean fichas fuera de una mano: la interfaz no modifica pilas.
     */
    fun recargarFichas(
        jugadores: List<Jugador>,
        fichasIniciales: Int = FICHAS_INICIALES,
        todos: Boolean = false
    ): List<Jugador> {
        require(fichasIniciales > 0) { "Las fichas iniciales deben ser positivas" }
        return jugadores.map { if (todos || it.pila <= 0) it.copy(pila = fichasIniciales) else it }
    }

    companion object {
        const val FICHAS_INICIALES = 1000
    }

    fun iniciarNuevaMano(
        variante: Variante,
        jugadoresActuales: List<Jugador>,
        dealerIndex: Int,
        generadorDeMazo: GeneradorDeMazo = MazoAleatorio(),
        ciegaGrande: Int = 20
    ): EstadoMano {
        require(jugadoresActuales.size >= 2) { "Se requieren al menos 2 jugadores" }
        val regla = reglasPara(variante)
        val configuracion = ConfiguracionPartida(ciegaGrande)
        val mazo = generadorDeMazo.nuevoMazo()

        // Jugadores limpios para la nueva mano; el reparto lo define la variante.
        val limpios = jugadoresActuales.map {
            it.copy(
                aporteEnCalle = 0,
                aporteTotal = 0,
                cartas = emptyList(),
                cartasVisibles = emptyList(),
                estado = EstadoJugador.Activo
            )
        }
        val repartoInicial = regla.repartirInicial(mazo, limpios)
        val primeraCalle = regla.calles.first()
        val estructura = regla.estructuraDeApuestas(configuracion, primeraCalle)

        // Apuestas obligatorias (ciegas, antes, bring-in): las define la variante, el motor las cobra.
        val jugadores = repartoInicial.jugadores.toMutableList()
        var bote = 0
        val historial = mutableListOf("Inicia mano de ${variante.nombreCompleto}")
        val forzadas = regla.apuestasForzadas(jugadores, dealerIndex, estructura)
        forzadas.forEach { forzada ->
            val indice = jugadores.indexOfFirst { it.asiento == forzada.asiento }
            check(indice >= 0) { "Aporte forzado para asiento inexistente: ${forzada.asiento}" }
            val jugador = jugadores[indice]
            val monto = minOf(jugador.pila, forzada.monto)
            if (forzada.tipo == TipoAporte.ANTE) {
                bote += monto
                jugadores[indice] = jugador.copy(
                    pila = jugador.pila - monto,
                    aporteTotal = jugador.aporteTotal + monto
                )
            } else {
                jugadores[indice] = jugador.copy(
                    pila = jugador.pila - monto,
                    aporteEnCalle = jugador.aporteEnCalle + monto,
                    aporteTotal = jugador.aporteTotal + monto
                )
                historial += "${jugador.nombre} paga ${forzada.tipo.descripcion} ($monto)"
            }
        }
        if (forzadas.any { it.tipo == TipoAporte.ANTE }) {
            historial += "Todos pagan ante (${estructura.ante})"
        }
        val listos = jugadores.map {
            if (it.pila == 0 && it.aporteTotal > 0) it.copy(estado = EstadoJugador.AllIn) else it
        }

        val base = EstadoMano(
            variante = variante,
            calle = primeraCalle,
            jugadores = listos,
            comunitarias = repartoInicial.comunitarias,
            mazoRestante = repartoInicial.mazoRestante,
            bote = bote,
            dealerIndex = dealerIndex,
            turnoActual = null,
            apuestaMasAlta = listos.maxOf { it.aporteEnCalle },
            subidaMinima = estructura.apuestaMinima,
            ciegaGrande = ciegaGrande,
            manoTerminada = false,
            ganadores = emptyList(),
            pendientes = listos.filter { it.estado == EstadoJugador.Activo }.map { it.asiento }.toSet(),
            historialAcciones = historial
        )
        return base.copy(turnoActual = primerEnActuar(regla, base))
    }

    /** Primer asiento activo con acción pendiente, según el orden que dicta la variante. */
    private fun primerEnActuar(regla: ReglasVariante, estado: EstadoMano): Int? =
        regla.determinarOrdenDeAccion(estado).firstOrNull { asiento ->
            asiento in estado.pendientes &&
                estado.jugadores.first { it.asiento == asiento }.estado == EstadoJugador.Activo
        }

    /**
     * Acciones legales con apuestas de tamaño fijo: la apuesta o subida tiene el monto que fija la
     * variante para la calle. El all-in solo es legal cuando la pila no alcanza para igualar o
     * para una subida completa; con fichas de sobra, apostar es siempre la apuesta fija.
     */
    fun accionesLegales(estado: EstadoMano): Set<Accion> {
        if (estado.manoTerminada || estado.turnoActual == null) return emptySet()

        val jugador = estado.jugadorEnTurno ?: return emptySet()
        if (jugador.estado != EstadoJugador.Activo || jugador.pila <= 0) return emptySet()

        val aIgualar = estado.apuestaMasAlta - jugador.aporteEnCalle
        val opciones = mutableSetOf<Accion>()

        if (aIgualar <= 0) {
            // No hay apuesta pendiente que igualar (si la apuesta fija excede su pila, apuesta todo)
            opciones.add(Accion.Check)
            opciones.add(Accion.Bet(minOf(estado.subidaMinima, jugador.pila)))
        } else {
            // Hay apuesta pendiente
            opciones.add(Accion.Fold)
            if (jugador.pila <= aIgualar) {
                // Solo puede ir All-In
                opciones.add(Accion.AllIn(jugador.pila))
            } else {
                opciones.add(Accion.Call(aIgualar))
                val montoSubida = aIgualar + estado.subidaMinima
                if (jugador.pila >= montoSubida) {
                    opciones.add(Accion.Raise(montoSubida))
                } else {
                    // Subida incompleta: va con todo lo que tiene
                    opciones.add(Accion.AllIn(jugador.pila))
                }
            }
        }
        return opciones
    }

    fun aplicar(estado: EstadoMano, accion: Accion): ResultadoAccion {
        val legales = accionesLegales(estado)
        if (legales.none { coincideAccion(it, accion) }) {
            return ResultadoAccion.Rechazada(
                motivo = "Acción no legal: $accion",
                accionesLegales = legales
            )
        }
        return ResultadoAccion.Aplicada(aplicarAccionLegal(estado, accion))
    }

    private fun aplicarAccionLegal(estado: EstadoMano, accion: Accion): EstadoMano {
        val jugador = estado.jugadorEnTurno ?: error("No hay jugador en turno")
        val indexJugador = estado.jugadores.indexOfFirst { it.asiento == jugador.asiento }

        var nuevaPila = jugador.pila
        var nuevoAporteEnCalle = jugador.aporteEnCalle
        var nuevoAporteTotal = jugador.aporteTotal
        var nuevoEstadoJugador = jugador.estado
        var nuevaApuestaMasAlta = estado.apuestaMasAlta
        var nuevaSubidaMinima = estado.subidaMinima
        val mensajeHistorial: String

        when (accion) {
            is Accion.Fold -> {
                nuevoEstadoJugador = EstadoJugador.Retirado
                mensajeHistorial = "${jugador.nombre} se retira (Fold)"
            }
            is Accion.Check -> {
                mensajeHistorial = "${jugador.nombre} pasa (Check)"
            }
            is Accion.Call -> {
                val diferencia = minOf(accion.monto, jugador.pila)
                nuevaPila -= diferencia
                nuevoAporteEnCalle += diferencia
                nuevoAporteTotal += diferencia
                if (nuevaPila == 0) nuevoEstadoJugador = EstadoJugador.AllIn
                mensajeHistorial = "${jugador.nombre} iguala $diferencia"
            }
            is Accion.Bet -> {
                val apuesta = minOf(accion.monto, jugador.pila)
                nuevaPila -= apuesta
                nuevoAporteEnCalle += apuesta
                nuevoAporteTotal += apuesta
                nuevaApuestaMasAlta = nuevoAporteEnCalle
                nuevaSubidaMinima = maxOf(nuevaSubidaMinima, apuesta)
                if (nuevaPila == 0) nuevoEstadoJugador = EstadoJugador.AllIn
                mensajeHistorial = "${jugador.nombre} apuesta $apuesta"
            }
            is Accion.Raise -> {
                val subida = minOf(accion.monto, jugador.pila)
                nuevaPila -= subida
                nuevoAporteEnCalle += subida
                nuevoAporteTotal += subida
                val incremento = nuevoAporteEnCalle - estado.apuestaMasAlta
                nuevaApuestaMasAlta = nuevoAporteEnCalle
                if (incremento > 0) {
                    nuevaSubidaMinima = maxOf(nuevaSubidaMinima, incremento)
                }
                if (nuevaPila == 0) nuevoEstadoJugador = EstadoJugador.AllIn
                mensajeHistorial = "${jugador.nombre} sube a $nuevoAporteEnCalle"
            }
            is Accion.AllIn -> {
                val total = jugador.pila
                nuevaPila = 0
                nuevoAporteEnCalle += total
                nuevoAporteTotal += total
                nuevoEstadoJugador = EstadoJugador.AllIn
                if (nuevoAporteEnCalle > nuevaApuestaMasAlta) {
                    nuevaSubidaMinima = maxOf(nuevaSubidaMinima, nuevoAporteEnCalle - nuevaApuestaMasAlta)
                    nuevaApuestaMasAlta = nuevoAporteEnCalle
                }
                mensajeHistorial = "${jugador.nombre} va ¡ALL-IN! ($total)"
            }
        }

        val jugadorActualizado = jugador.copy(
            pila = nuevaPila,
            aporteEnCalle = nuevoAporteEnCalle,
            aporteTotal = nuevoAporteTotal,
            estado = nuevoEstadoJugador
        )

        val nuevosJugadores = estado.jugadores.toMutableList()
        nuevosJugadores[indexJugador] = jugadorActualizado

        val activos = nuevosJugadores.filter { it.estaEnJuego }
        // Si sólo queda uno activo, gana de inmediato
        if (activos.size == 1) {
            val ganador = activos.first()
            val totalBote = estado.bote + nuevosJugadores.sumOf { it.aporteEnCalle }
            val indexGanador = nuevosJugadores.indexOfFirst { it.asiento == ganador.asiento }
            nuevosJugadores[indexGanador] = ganador.copy(pila = ganador.pila + totalBote)

            return estado.copy(
                jugadores = nuevosJugadores.map { it.copy(aporteEnCalle = 0) },
                bote = 0,
                turnoActual = null,
                pendientes = emptySet(),
                manoTerminada = true,
                ganadores = listOf(GanadorInfo(ganador, totalBote, "Todos los demás se retiraron")),
                historialAcciones = estado.historialAcciones + mensajeHistorial +
                        "¡${ganador.nombre} gana el bote de $totalBote por retiro!"
            )
        }

        // Una subida reabre la acción para todos los demás; si no, solo se quita a quien actuó.
        val seSubio = nuevaApuestaMasAlta > estado.apuestaMasAlta
        val nuevosPendientes: Set<Int> = if (seSubio) {
            nuevosJugadores
                .filter { it.estado == EstadoJugador.Activo && it.asiento != jugador.asiento }
                .map { it.asiento }
                .toSet()
        } else {
            estado.pendientes - jugador.asiento
        }

        val siguienteAsiento = siguienteConPendiente(nuevosJugadores, indexJugador + 1, nuevosPendientes)
        val estadoIntermedio = estado.copy(
            jugadores = nuevosJugadores,
            apuestaMasAlta = nuevaApuestaMasAlta,
            subidaMinima = nuevaSubidaMinima,
            pendientes = nuevosPendientes,
            historialAcciones = estado.historialAcciones + mensajeHistorial
        )

        return if (siguienteAsiento != null) {
            // Continúa la ronda de apuestas en esta misma calle
            estadoIntermedio.copy(turnoActual = siguienteAsiento)
        } else {
            // Ronda de apuestas completada: pasar a la siguiente calle
            avanzarCalle(estadoIntermedio)
        }
    }

    private fun coincideAccion(a: Accion, b: Accion): Boolean = when {
        a is Accion.Fold && b is Accion.Fold -> true
        a is Accion.Check && b is Accion.Check -> true
        a is Accion.Call && b is Accion.Call -> a.monto == b.monto
        a is Accion.Bet && b is Accion.Bet -> a.monto == b.monto
        a is Accion.Raise && b is Accion.Raise -> a.monto == b.monto
        a is Accion.AllIn && b is Accion.AllIn -> a.monto == b.monto
        else -> false
    }

    /** Primer jugador activo con acción pendiente, recorriendo la mesa desde [desdeIndex]. */
    private fun siguienteConPendiente(
        jugadores: List<Jugador>,
        desdeIndex: Int,
        pendientes: Set<Int>
    ): Int? {
        val n = jugadores.size
        for (i in 0 until n) {
            val j = jugadores[(desdeIndex + i) % n]
            if (j.estado == EstadoJugador.Activo && j.asiento in pendientes) return j.asiento
        }
        return null
    }

    private fun avanzarCalle(estado: EstadoMano): EstadoMano {
        val regla = reglasPara(estado.variante)
        val totalBote = estado.bote + estado.jugadores.sumOf { it.aporteEnCalle }
        val jugadoresLimpio = estado.jugadores.map { it.copy(aporteEnCalle = 0) }

        val calles = regla.calles
        val indiceCalleActual = calles.indexOf(estado.calle)

        if (indiceCalleActual >= calles.lastIndex) {
            // Llegamos al Showdown
            return resolverShowdown(estado.copy(jugadores = jugadoresLimpio, bote = totalBote))
        }

        // Siguiente calle
        val siguienteCalle = calles[indiceCalleActual + 1]
        val reparto = regla.repartirCalle(
            calle = siguienteCalle,
            mazo = estado.mazoRestante,
            jugadores = jugadoresLimpio,
            comunitarias = estado.comunitarias
        )
        val jugadoresRepartidos = reparto.jugadores
        val nuevasComunitarias = reparto.comunitarias

        // Todos los activos deben actuar en la nueva calle (si solo queda uno con fichas, no hay decisión).
        val activos = jugadoresRepartidos.filter { it.estado == EstadoJugador.Activo }
        val pendientes = if (activos.size > 1) activos.map { it.asiento }.toSet() else emptySet()
        val estructura = regla.estructuraDeApuestas(ConfiguracionPartida(estado.ciegaGrande), siguienteCalle)

        val nuevoEstado = estado.copy(
            pendientes = pendientes,
            calle = siguienteCalle,
            jugadores = jugadoresRepartidos,
            comunitarias = nuevasComunitarias,
            mazoRestante = reparto.mazoRestante,
            bote = totalBote,
            turnoActual = null,
            apuestaMasAlta = 0,
            subidaMinima = estructura.apuestaMinima,
            historialAcciones = estado.historialAcciones + "--- Entrando a ${siguienteCalle.etiqueta} ---"
        )
        val primerTurno = primerEnActuar(regla, nuevoEstado)
        // Si todos los jugadores que siguen en la mano están all-in, no hay
        // más decisiones posibles: repartir las calles restantes y resolver.
        return if (primerTurno == null) avanzarCalle(nuevoEstado) else nuevoEstado.copy(turnoActual = primerTurno)
    }

    private fun resolverShowdown(estado: EstadoMano): EstadoMano {
        val regla = reglasPara(estado.variante)
        val contendientes = estado.jugadores.filter { it.estaEnJuego }
        val ganadores = mutableListOf<GanadorInfo>()
        val jugadoresActualizados = estado.jugadores.toMutableList()
        val distribucion = calculadorDeBotes.calcular(estado.jugadores)
        distribucion.devoluciones.forEach { (asiento, monto) ->
            val idx = jugadoresActualizados.indexOfFirst { it.asiento == asiento }
            check(idx >= 0) { "Devolución para asiento inexistente: $asiento" }
            val jugador = jugadoresActualizados[idx]
            jugadoresActualizados[idx] = jugador.copy(pila = jugador.pila + monto)
        }
        val ordenAsientos = ordenDesdeDealer(estado)

        distribucion.botes.forEachIndexed { indiceBote, bote ->
            val elegibles = contendientes.filter { it.asiento in bote.asientosElegibles }
            val porciones = regla.evaluarPorciones(elegibles, estado.comunitarias)
            require(porciones.isNotEmpty()) { "Las reglas deben devolver al menos una porción evaluada" }
            require(porciones.sumOf { it.peso } > 0) { "El peso total de porciones debe ser positivo" }
            val pesoTotal = porciones.sumOf { it.peso }
            val montosPorcion = repartirEntrePorciones(bote.monto, porciones, pesoTotal)

            porciones.forEachIndexed { indicePorcion, porcion ->
                distribuirPorcion(
                    porcion = porcion,
                    monto = montosPorcion[indicePorcion],
                    ordenAsientos = ordenAsientos,
                    jugadoresActualizados = jugadoresActualizados,
                    ganadores = ganadores,
                    etiquetaBote = if (distribucion.botes.size > 1) "Bote ${indiceBote + 1} · " else ""
                )
            }
        }

        val resumen = ganadores.joinToString(" y ") { "${it.jugador.nombre} (+$${it.montoGanado}: ${it.descripcionMano})" }

        return estado.copy(
            jugadores = jugadoresActualizados,
            bote = 0,
            turnoActual = null,
            manoTerminada = true,
            calle = Calle.SHOWDOWN,
            ganadores = ganadores,
            historialAcciones = estado.historialAcciones + "¡Showdown finalizado! Ganador(es): $resumen"
        )
    }

    private fun distribuirPorcion(
        porcion: PorcionEvaluada,
        monto: Int,
        ordenAsientos: List<Int>,
        jugadoresActualizados: MutableList<Jugador>,
        ganadores: MutableList<GanadorInfo>,
        etiquetaBote: String
    ) {
        val mejor = porcion.evaluaciones.maxOf { it.resultado }
        val empatados = porcion.evaluaciones.filter { it.resultado.compareTo(mejor) == 0 }
        val ordenados = empatados.sortedBy { ordenAsientos.indexOf(it.asiento) }
        val premioBase = monto / ordenados.size
        var fichasRestantes = monto % ordenados.size

        ordenados.forEach { evaluacion ->
            val premio = premioBase + if (fichasRestantes-- > 0) 1 else 0
            val jugadorIndex = jugadoresActualizados.indexOfFirst { it.asiento == evaluacion.asiento }
            check(jugadorIndex >= 0) { "Evaluación de asiento inexistente: ${evaluacion.asiento}" }
            val jugador = jugadoresActualizados[jugadorIndex]
            jugadoresActualizados[jugadorIndex] = jugador.copy(pila = jugador.pila + premio)
            ganadores.add(
                GanadorInfo(
                    jugador = jugador,
                    montoGanado = premio,
                    descripcionMano = "$etiquetaBote${porcion.nombre} (${evaluacion.resultado.categoria.nombre}: ${evaluacion.resultado.desempate.joinToString()})",
                    esBaja = porcion.esBaja
                )
            )
        }
    }

    private fun repartirEntrePorciones(
        total: Int,
        porciones: List<PorcionEvaluada>,
        pesoTotal: Int
    ): List<Int> {
        val montos = porciones.map { (total.toLong() * it.peso / pesoTotal).toInt() }.toMutableList()
        var restantes = total - montos.sum()
        val ordenResto = porciones.indices.sortedWith(
            compareByDescending<Int> { (total.toLong() * porciones[it].peso) % pesoTotal }
                .thenByDescending { porciones[it].prioridadResto }
                .thenBy { it }
        )
        var cursor = 0
        while (restantes > 0) {
            montos[ordenResto[cursor % ordenResto.size]]++
            restantes--
            cursor++
        }
        return montos
    }

    private fun ordenDesdeDealer(estado: EstadoMano): List<Int> {
        val jugadores = estado.jugadores
        if (jugadores.isEmpty()) return emptyList()
        return (1..jugadores.size).map { desplazamiento ->
            jugadores[(estado.dealerIndex + desplazamiento) % jugadores.size].asiento
        }
    }
}
