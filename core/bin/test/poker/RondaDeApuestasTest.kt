package poker

import poker.modelo.Accion
import poker.modelo.Calle
import poker.modelo.Jugador
import poker.modelo.MazoFijo
import poker.modelo.Variante
import poker.modelo.mazoOrdenado
import poker.motor.CalculadorDeBotes
import poker.motor.EstadoMano
import poker.motor.MotorDeJuego
import poker.motor.ResultadoAccion
import poker.variantes.reglasPredeterminadas
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RondaDeApuestasTest {
    private val motor = MotorDeJuego(reglasPredeterminadas())

    private fun mano(): EstadoMano = motor.iniciarNuevaMano(
        variante = Variante.HOLDEM,
        jugadoresActuales = (0..2).map { Jugador(it, "P$it", 500) },
        dealerIndex = 0,
        generadorDeMazo = MazoFijo(mazoOrdenado())
    )

    private fun aplicar(e: EstadoMano, a: Accion): EstadoMano =
        (motor.aplicar(e, a) as ResultadoAccion.Aplicada).estado

    @Test
    fun `la ciega grande tiene opcion y todos pasan antes de avanzar la calle`() {
        var e = mano()
        e = aplicar(e, Accion.Call(20))   // P0
        e = aplicar(e, Accion.Call(10))   // P1 (ciega chica)
        assertEquals(Calle.PREFLOP, e.calle)
        assertEquals(2, e.turnoActual)    // la ciega grande aún decide
        e = aplicar(e, Accion.Check)
        assertEquals(Calle.FLOP, e.calle)

        e = aplicar(e, Accion.Check)      // P1
        e = aplicar(e, Accion.Check)      // P2
        assertEquals(Calle.FLOP, e.calle) // P0 aún no actúa
        e = aplicar(e, Accion.Check)      // P0
        assertEquals(Calle.TURN, e.calle)
    }

    @Test
    fun `una subida reabre la accion para quienes ya habian actuado`() {
        var e = mano()
        e = aplicar(e, Accion.Call(20))   // P0
        e = aplicar(e, Accion.Call(10))   // P1
        e = aplicar(e, Accion.Bet(20))    // P2 (ciega grande) sube su apuesta
        assertEquals(Calle.PREFLOP, e.calle)
        assertEquals(0, e.turnoActual)    // P0 debe responder a la subida
    }

    @Test
    fun `una accion ilegal es rechazada y no altera el estado`() {
        val e = mano()
        val legalesAntes = motor.accionesLegales(e)
        val resultado = motor.aplicar(e, Accion.Check) // hay una ciega pendiente
        assertTrue(resultado is ResultadoAccion.Rechazada)
        assertEquals(legalesAntes, motor.accionesLegales(e))
        assertEquals(e, mano())
    }

    @Test
    fun `un aporte de quien se retiro no genera un bote secundario`() {
        val jugadores = listOf(
            Jugador(0, "A", 940, aporteTotal = 60),
            Jugador(1, "B", 990, aporteTotal = 10, estado = poker.modelo.EstadoJugador.Retirado),
            Jugador(2, "C", 940, aporteTotal = 60)
        )
        val distribucion = CalculadorDeBotes().calcular(jugadores)
        assertEquals(1, distribucion.botes.size)
        assertEquals(130, distribucion.botes.first().monto)
    }
}
