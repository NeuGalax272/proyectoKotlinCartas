package poker

import poker.evaluacion.Categoria
import poker.modelo.Accion
import poker.modelo.Carta
import poker.modelo.EstadoJugador
import poker.modelo.Jugador
import poker.modelo.MazoAleatorio
import poker.modelo.MazoFijo
import poker.modelo.Palo
import poker.modelo.Rango
import poker.modelo.Variante
import poker.modelo.mazoOrdenado
import poker.motor.Bote
import poker.motor.CalculadorDeBotes
import poker.motor.EstadoMano
import poker.motor.MotorDeJuego
import poker.motor.ResultadoAccion
import poker.variantes.HoldemReglas
import poker.variantes.SevenCardStudReglas
import poker.variantes.reglasPredeterminadas
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BotesEvaluacionYMazoTest {
    private val motor = MotorDeJuego(reglasPredeterminadas())

    private fun c(rango: Rango, palo: Palo) = Carta(rango, palo)

    /** Juega la mano hasta el final igualando o pasando siempre. */
    private fun jugarPasivo(inicial: EstadoMano): EstadoMano {
        var e = inicial
        var pasos = 0
        while (!e.manoTerminada) {
            val legales = motor.accionesLegales(e)
            val accion = legales.firstOrNull { it is Accion.Call } ?: legales.first { it is Accion.Check }
            e = (motor.aplicar(e, accion) as ResultadoAccion.Aplicada).estado
            check(++pasos < 200) { "La mano no termina" }
        }
        return e
    }

    // ---------- Botes ----------

    @Test
    fun `dos all-in de distinto tamano generan bote principal y secundario`() {
        val jugadores = listOf(
            Jugador(0, "A", 0, aporteTotal = 100, estado = EstadoJugador.AllIn),
            Jugador(1, "B", 0, aporteTotal = 300, estado = EstadoJugador.AllIn),
            Jugador(2, "C", 200, aporteTotal = 300, estado = EstadoJugador.Activo)
        )
        val distribucion = CalculadorDeBotes().calcular(jugadores)
        assertEquals(
            listOf(Bote(300, setOf(0, 1, 2)), Bote(400, setOf(1, 2))),
            distribucion.botes
        )
        assertEquals(700, distribucion.botes.sumOf { it.monto })
    }

    @Test
    fun `un empate divide el bote en partes iguales`() {
        // Escalera del 6 al 10 en la mesa; ninguno la mejora con sus cartas.
        val inicio = listOf(
            c(Rango.DOS, Palo.CORAZONES), c(Rango.TRES, Palo.DIAMANTES),   // jugador 0
            c(Rango.DOS, Palo.TREBOLES), c(Rango.TRES, Palo.PICAS),        // jugador 1
            c(Rango.SEIS, Palo.CORAZONES), c(Rango.SIETE, Palo.DIAMANTES), c(Rango.OCHO, Palo.TREBOLES),
            c(Rango.NUEVE, Palo.PICAS), c(Rango.DIEZ, Palo.CORAZONES)
        )
        val mazo = inicio + mazoOrdenado().filter { it !in inicio }
        val jugadores = listOf(Jugador(0, "A", 500), Jugador(1, "B", 500))

        val final = jugarPasivo(motor.iniciarNuevaMano(Variante.HOLDEM, jugadores, 0, MazoFijo(mazo)))

        assertEquals(setOf(0, 1), final.ganadores.map { it.jugador.asiento }.toSet())
        assertTrue(final.ganadores.all { it.montoGanado == 20 })
        assertEquals(listOf(500, 500), final.jugadores.map { it.pila })
    }

    // ---------- Manos completas ----------

    @Test
    fun `la misma semilla produce exactamente la misma mano`() {
        fun jugar(): EstadoMano = jugarPasivo(
            motor.iniciarNuevaMano(
                Variante.OMAHA,
                listOf(Jugador(0, "A", 500), Jugador(1, "B", 500), Jugador(2, "C", 500)),
                0, MazoAleatorio(99L)
            )
        )
        val a = jugar()
        val b = jugar()
        assertEquals(a.historialAcciones, b.historialAcciones)
        assertEquals(a.jugadores.map { it.pila }, b.jugadores.map { it.pila })
        assertEquals(1500, a.jugadores.sumOf { it.pila })
    }

    // ---------- Evaluación ----------

    @Test
    fun `holdem toma las mejores cinco de siete y el color le gana a la escalera`() {
        val reglas = HoldemReglas()
        val mesa = listOf(
            c(Rango.DIEZ, Palo.CORAZONES), c(Rango.NUEVE, Palo.CORAZONES), c(Rango.OCHO, Palo.PICAS),
            c(Rango.DOS, Palo.CORAZONES), c(Rango.REY, Palo.TREBOLES)
        )
        val color = reglas.evaluarJugador(listOf(c(Rango.AS, Palo.CORAZONES), c(Rango.TRES, Palo.CORAZONES)), mesa)
        val escalera = reglas.evaluarJugador(listOf(c(Rango.SIETE, Palo.DIAMANTES), c(Rango.SEIS, Palo.PICAS)), mesa)
        assertEquals(Categoria.COLOR, color.categoria)
        assertEquals(Categoria.ESCALERA, escalera.categoria)
        assertTrue(color > escalera)
    }

    @Test
    fun `stud evalua la mejor mano de cinco entre siete cartas propias`() {
        val siete = listOf(
            c(Rango.REY, Palo.CORAZONES), c(Rango.REY, Palo.DIAMANTES), c(Rango.REY, Palo.TREBOLES),
            c(Rango.CINCO, Palo.PICAS), c(Rango.CINCO, Palo.CORAZONES),
            c(Rango.DOS, Palo.DIAMANTES), c(Rango.NUEVE, Palo.TREBOLES)
        )
        assertEquals(Categoria.FULL_HOUSE, SevenCardStudReglas().evaluarJugador(siete, emptyList()).categoria)
    }

    // ---------- Fichas, límites y mazo ----------

    @Test
    fun `el motor recarga fichas solo a quien se quedo sin ellas`() {
        val jugadores = listOf(Jugador(0, "A", 0), Jugador(1, "B", 350))
        assertEquals(listOf(1000, 350), motor.recargarFichas(jugadores).map { it.pila })
        assertEquals(listOf(1000, 1000), motor.recargarFichas(jugadores, todos = true).map { it.pila })
    }

    @Test
    fun `stud rechaza mas de siete jugadores porque el mazo no alcanza`() {
        val ocho = (0 until 8).map { Jugador(it, "P$it", 500) }
        assertFailsWith<IllegalArgumentException> {
            motor.iniciarNuevaMano(Variante.SEVEN_CARD_STUD, ocho, 0, MazoFijo(mazoOrdenado()))
        }
    }

    @Test
    fun `el mazo tiene 52 cartas sin repetir y es reproducible con semilla`() {
        val a = MazoAleatorio(42).nuevoMazo()
        assertEquals(52, a.size)
        assertEquals(52, a.toSet().size)
        assertEquals(a, MazoAleatorio(42).nuevoMazo())
        assertTrue(a != MazoAleatorio(7).nuevoMazo())
        assertEquals(mazoOrdenado(), MazoFijo(mazoOrdenado()).nuevoMazo())
    }

    @Test
    fun `un mazo fijo incompleto o con cartas repetidas es invalido`() {
        assertFailsWith<IllegalArgumentException> { MazoFijo(mazoOrdenado().take(51)) }
        assertFailsWith<IllegalArgumentException> {
            MazoFijo(mazoOrdenado().take(51) + mazoOrdenado().first())
        }
    }
}
